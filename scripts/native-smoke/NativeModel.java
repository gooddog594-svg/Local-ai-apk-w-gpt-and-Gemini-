package com.localai.workspace;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

// Host-side fixture for the identical JNI names used by the Android class.
public final class NativeModel {
    private native long open(String path);
    private native void release(long model);
    private native long[] modelMemoryShape(long model);
    private native long createContext(long model, int tokens, int threads);
    private native void freeContext(long context);
    private native byte[] generateNative(long model, long context, int[] roles,
                                         byte[][] bodies, int maxOutput, int contextLimit, long[] metrics) throws InterruptedException;

    private static byte[] bytes(String text) { return text.getBytes(StandardCharsets.UTF_8); }

    private String generate(long model, long ctx, int[] roles, String... content) throws InterruptedException {
        byte[][] bodies = new byte[content.length][];
        for (int i = 0; i < content.length; i++) bodies[i] = bytes(content[i]);
        long[] metrics = new long[6];
        byte[] result = generateNative(model, ctx, roles, bodies, 64, 512, metrics);
        if (metrics[0] <= 0 || metrics[1] <= 0 || metrics[0] + metrics[1] > metrics[2] || metrics[2] != 512 || metrics[3] < 0 || metrics[4] < 0 || metrics[5] < metrics[3]) throw new AssertionError("Invalid inference metrics");
        if (result == null) throw new AssertionError("Null output");
        String reply = new String(result, StandardCharsets.UTF_8);
        if (reply.isBlank()) throw new AssertionError("Empty model response");
        return reply;
    }

    private void smoke(String path) throws InterruptedException {
        long model = open(path);
        if (model == 0) throw new AssertionError("Model failed to load: " + path);
        long ctx = 0;
        try {
            long[] shape = modelMemoryShape(model);
            if (shape == null || shape.length != 2 || shape[0] < 10240 || shape[1] < 0) throw new AssertionError("Invalid model memory shape");
            System.out.println("Model context training limit: " + shape[0] + "; estimated bytes per token: " + shape[1]);
            ctx = createContext(model, 512, 2);
            if (ctx == 0) throw new AssertionError("Context failed");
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
            String next = generate(model, ctx, new int[]{1, 2, 1},
                "Reply briefly with the word hello.", first, "Now say goodbye.");
            System.out.println("PASS " + Path.of(path).getFileName()
                + ": both turns returned nonblank text (" + first.length() + ", " + next.length() + " chars)");
            freeContext(ctx);
            ctx = 0;
            ctx = createContext(model, 10240, 2);
            if (ctx == 0) throw new AssertionError("Long context allocation failed");
            long[] metrics = new long[6];
            byte[] result = generateNative(model, ctx, new int[]{1},
                new byte[][]{bytes("Read this repeated text: " + "word ".repeat(700) + " Reply with hello.")}, 32, 10240, metrics);
            if (result == null || result.length == 0 || metrics[0] <= 512 || metrics[2] != 10240 || metrics[0] + metrics[1] > metrics[2])
                throw new AssertionError("Long context generation failed: " + java.util.Arrays.toString(metrics));
            System.out.println("PASS 10240-token context with " + metrics[0] + " prompt tokens");
        } finally {
            if (ctx != 0) freeContext(ctx);
            release(model);
        }
    }

    public static void main(String[] args) throws InterruptedException {
        if (args.length != 3) throw new IllegalArgumentException("Expected lib and two model paths");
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
        test.smoke(args[1]);
        test.smoke(args[2]);
    }
}
