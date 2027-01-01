package com.localai.workspace;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

// Host-side fixture for the identical JNI names used by the Android class.
public final class NativeModel {
    private native long open(String path);
    private native long openAccelerated(String path, int layers);
    private native long openAcceleratedMeasured(String path, int layers, long[] allocation);
    private native void release(long model);
    private native long[] modelMemoryShape(long model);
    private native long createContext(long model, int tokens, int threads);
    private native void freeContext(long context);
    private native int setContextThreads(long context, int threads);
    public interface PartialObserver { void onPartial(byte[] bytes, int tokens); }
    private native byte[] generateNative(long model, long context, int[] roles,
                                         byte[][] bodies, int maxOutput, int contextLimit, long[] metrics, PartialObserver observer) throws InterruptedException;

    private static byte[] bytes(String text) { return text.getBytes(StandardCharsets.UTF_8); }

    private String generate(long model, long ctx, int[] roles, String... content) throws InterruptedException {
        byte[][] bodies = new byte[content.length][];
        for (int i = 0; i < content.length; i++) bodies[i] = bytes(content[i]);
        long[] metrics = new long[6];
        byte[] result = generateNative(model, ctx, roles, bodies, 64, 512, metrics, null);
        if (metrics[0] <= 0 || metrics[1] <= 0 || metrics[0] + metrics[1] > metrics[2] || metrics[2] != 512 || metrics[3] < 0 || metrics[4] < 0 || metrics[5] < metrics[3]) throw new AssertionError("Invalid inference metrics");
        if (result == null) throw new AssertionError("Null output");
        String reply = new String(result, StandardCharsets.UTF_8);
        if (reply.isBlank()) throw new AssertionError("Empty model response");
        return reply;
    }

    private long smoke(String path, boolean accelerated) throws InterruptedException {
        long[] allocation = new long[1];
        long model = accelerated ? openAcceleratedMeasured(path, 8, allocation) : open(path);
        if (model == 0) throw new AssertionError("Model failed to load: " + path);
        long ctx = 0;
        try {
            if (accelerated && allocation[0] <= 0) throw new AssertionError("Missing GPU allocation evidence");
            if (accelerated) System.out.println("GPU weight buffers: " + allocation[0] + " approximate bytes");
            long[] shape = modelMemoryShape(model);
            if (shape == null || shape.length != 2 || shape[0] < 10240 || shape[1] < 0) throw new AssertionError("Invalid model memory shape");
            System.out.println("Model context training limit: " + shape[0] + "; estimated bytes per token: " + shape[1]);
            ctx = createContext(model, 512, 2);
            if (ctx == 0) throw new AssertionError("Context failed");
            if (setContextThreads(ctx, 1) != 1) throw new AssertionError("Unable to reduce resident threads");
            String first = generate(model, ctx, new int[]{1}, "Reply briefly with the word hello.");
            Thread.currentThread().interrupt();
            try {
                generate(model, ctx, new int[]{1}, "Cancelled request");
                throw new AssertionError("Interrupted JNI generation did not cancel");
            } catch (InterruptedException expected) {
                System.out.println("PASS cancellation reported as InterruptedException");
            } finally {
                Thread.interrupted();
            }
            if (setContextThreads(ctx, 2) != 2) throw new AssertionError("Unable to restore resident threads");
            try {
                setContextThreads(ctx, 0);
                throw new AssertionError("Invalid thread count accepted");
            } catch (IllegalStateException expected) { /* rejected */ }
            // Request enough output to exercise the real native checkpoint callback.
            final int[] lastTokens = {0};
            final byte[][] lastBytes = {new byte[0]};
            long[] observedMetrics = new long[7];
            byte[] observed = generateNative(model, ctx, new int[]{1},
                new byte[][]{bytes("List the numbers from one to twenty, one number per line.")}, 64, 512, observedMetrics,
                (partial, tokens) -> {
                    if (tokens <= lastTokens[0] || partial.length < lastBytes[0].length ||
                        !java.util.Arrays.equals(lastBytes[0], java.util.Arrays.copyOf(partial, lastBytes[0].length)))
                        throw new AssertionError("Invalid cumulative partial checkpoint");
                    lastTokens[0] = tokens;
                    lastBytes[0] = partial;
                });
            if (observed == null || observed.length == 0 ||
                !java.util.Arrays.equals(lastBytes[0], java.util.Arrays.copyOf(observed, lastBytes[0].length)) ||
                (observedMetrics[1] >= 8 && lastTokens[0] < 8))
                throw new AssertionError("Partial callback did not match generated reply");
            System.out.println("PASS partial checkpoint at " + lastTokens[0] + " tokens");
            String next = generate(model, ctx, new int[]{1, 2, 1},
                "Reply briefly with the word hello.", first, "Now say goodbye.");
            System.out.println("PASS " + Path.of(path).getFileName()
                + ": both turns returned nonblank text (" + first.length() + ", " + next.length() + " chars)");
            long[] trimmed = new long[7];
            byte[] compact = generateNative(model, ctx, new int[]{1, 2, 1},
                new byte[][]{bytes("word ".repeat(1000)), bytes("Earlier reply"), bytes("Reply briefly with hello.")},
                32, 512, trimmed, null);
            if (compact == null || compact.length == 0 || trimmed[6] != 2 || trimmed[0] + trimmed[1] > trimmed[2])
                throw new AssertionError("Context trimming failed: " + java.util.Arrays.toString(trimmed));
            System.out.println("PASS native context trimming omitted " + trimmed[6] + " earlier messages");
            freeContext(ctx);
            ctx = 0;
            ctx = createContext(model, 10240, 2);
            if (ctx == 0) throw new AssertionError("Long context allocation failed");
            long[] metrics = new long[6];
            byte[] result = generateNative(model, ctx, new int[]{1},
                new byte[][]{bytes("Read this repeated text: " + "word ".repeat(700) + " Reply with hello.")}, 32, 10240, metrics, null);
            if (result == null || result.length == 0 || metrics[0] <= 512 || metrics[2] != 10240 || metrics[0] + metrics[1] > metrics[2])
                throw new AssertionError("Long context generation failed: " + java.util.Arrays.toString(metrics));
            System.out.println("PASS 10240-token context with " + metrics[0] + " prompt tokens");
            return allocation[0];
        } finally {
            if (ctx != 0) freeContext(ctx);
            release(model);
        }
    }

    public static void main(String[] args) throws InterruptedException {
        boolean vulkan = args.length > 0 && args[args.length - 1].equals("--vulkan");
        int modelCount = args.length - 1 - (vulkan ? 1 : 0);
        if (modelCount < 2 || modelCount > 3 || (vulkan && modelCount != 2))
            throw new IllegalArgumentException("Expected lib and two or three CPU model paths, or two with --vulkan");
        System.load(args[0]);
        NativeModel test = new NativeModel();
        try {
            long model = test.open(args[1] + ".missing");
            if (model != 0) test.release(model);
            throw new AssertionError("Missing model did not report loader diagnostics");
        } catch (IllegalStateException expected) {
            if (!expected.getMessage().contains("Cannot load GGUF"))
                throw new AssertionError("Missing actionable diagnostics", expected);
        }
        for (int layers : new int[]{-1, 0, 1025}) {
            try {
                long model = test.openAccelerated(args[1], layers);
                if (model != 0) test.release(model);
                throw new AssertionError("Invalid GPU layer count accepted: " + layers);
            } catch (IllegalStateException expected) {
                if (!expected.getMessage().contains("Invalid GPU layer count"))
                    throw new AssertionError("Incorrect layer diagnostic", expected);
            }
        }
        try {
            test.openAcceleratedMeasured(args[1], 8, new long[0]);
            throw new AssertionError("Invalid GPU allocation metrics accepted");
        } catch (IllegalStateException expected) {
            if (!expected.getMessage().contains("Invalid GPU allocation metrics buffer")) throw expected;
        }
        if (!vulkan) {
            try {
                long model = test.openAccelerated(args[1], 8);
                if (model != 0) test.release(model);
                throw new AssertionError("CPU-only bridge accepted GPU offload");
            } catch (IllegalStateException expected) {
                if (!expected.getMessage().contains("GPU offload unavailable"))
                    throw new AssertionError("Incorrect GPU availability diagnostic", expected);
            }
            System.out.println("PASS invalid GPU layers and unsupported GPU rejection");
        }
        for (int i = 1; i <= modelCount; i++) test.smoke(args[i], false);
        if (vulkan) {
            System.out.println("Running additional Vulkan offload smoke (not a physical GPU benchmark)");
            test.smoke(args[1], true);
            long partial = test.smoke(args[2], true);
            long[] full = new long[1];
            long fullModel = test.openAcceleratedMeasured(args[2], 1024, full);
            if (fullModel == 0) throw new AssertionError("Full offload load failed");
            try {
                if (full[0] <= partial) throw new AssertionError("Full request did not allocate more model weights than 8 layers");
                System.out.println("PASS full-request GPU weight allocation exceeds partial request: " + full[0] + " > " + partial);
            } finally { test.release(fullModel); }
        }
    }
}
