package com.localai.workspace

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal enum class StarterKind(val label: String) { TASKS("Task list"), NOTES("Notes") }
internal data class StarterFile(val path: String, val content: String)

/** Generates an actual offline web starter. It never launches or evaluates generated code. */
internal object StarterProject {
    private fun escape(value: String) = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun create(title: String, kind: StarterKind): List<StarterFile> {
        val name = title.trim()
        require(name.length in 1..80 && name.none { it.isISOControl() }) { "Enter a project name (1–80 characters)" }
        val safeName = escape(name)
        val item = if (kind == StarterKind.TASKS) "task" else "note"
        val html = """<!doctype html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>$safeName</title><link rel="stylesheet" href="styles.css"></head>
<body><main><h1>$safeName</h1>
<form id="entry-form"><label for="entry">New $item</label>
<textarea id="entry" required maxlength="500" rows="3"></textarea>
<button>Add $item</button></form><ul id="entries" aria-live="polite"></ul>
<p id="status" role="status"></p></main><script src="app.js"></script></body></html>
"""
        val css = """* { box-sizing: border-box; }
body { margin: 0; font: 16px system-ui, sans-serif; background: #eef2f5; color: #182b38; }
main { max-width: 42rem; margin: 2rem auto; padding: 1.5rem; background: white; border-radius: 1rem; }
form { display: grid; gap: .6rem; }
textarea { font: inherit; padding: .75rem; border: 1px solid #527082; border-radius: .5rem; }
button { font: inherit; background: #12675f; color: white; border: 0; padding: .65rem; border-radius: .5rem; cursor: pointer; }
li { display: flex; gap: .5rem; align-items: center; margin: .6rem 0; overflow-wrap: anywhere; }
li span { flex: 1; white-space: pre-wrap; }
.done { text-decoration: line-through; }
"""
        val js = """'use strict';
const form = document.querySelector('#entry-form');
const input = document.querySelector('#entry');
const list = document.querySelector('#entries');
const status = document.querySelector('#status');
const isTasks = ${kind == StarterKind.TASKS};
const key = 'local-starter:' + document.title;
let items = [];
try {
  const saved = JSON.parse(localStorage.getItem(key) || '[]');
  if (Array.isArray(saved)) items = saved.filter(x => x && typeof x.text === 'string').slice(0, 200);
} catch { status.textContent = 'Saved entries could not be loaded.'; }
function save() {
  try { localStorage.setItem(key, JSON.stringify(items)); }
  catch { status.textContent = 'Storage unavailable; changes are session-only.'; }
}
function render() {
  list.replaceChildren();
  items.forEach((item, i) => {
    const row = document.createElement('li');
    const label = document.createElement('span');
    label.textContent = item.text;
    if (isTasks && item.done) label.className = 'done';
    row.append(label);
    if (isTasks) {
      const toggle = document.createElement('button');
      toggle.textContent = item.done ? 'Undo' : 'Done';
      toggle.addEventListener('click', () => { item.done = !item.done; save(); render(); });
      row.append(toggle);
    }
    const del = document.createElement('button');
    del.textContent = 'Remove';
    del.addEventListener('click', () => { items.splice(i, 1); save(); render(); });
    row.append(del);
    list.append(row);
  });
}
form.addEventListener('submit', event => {
  event.preventDefault();
  const text = input.value.trim();
  if (!text) return;
  if (items.length >= 200) { status.textContent = 'Entry limit reached.'; return; }
  items.push({text, done: false}); input.value = ''; save(); render();
});
render();
"""
        val readme = """# $name

Generated offline ${kind.label.lowercase()} web starter.

Open index.html with a compatible browser or serve the extracted folder using your own trusted local development server. Storage depends on browser settings. No server, account, analytics, dependencies, or network requests are required.

This is a source project, not an Android APK. Review the files before deploying or modifying them. The Android app does not execute generated code.
"""
        return listOf(StarterFile("index.html", html), StarterFile("styles.css", css),
            StarterFile("app.js", js), StarterFile("README.md", readme))
    }

    fun writeZip(files: List<StarterFile>, output: OutputStream) {
        require(files.map { it.path } == listOf("index.html", "styles.css", "app.js", "README.md"))
        ZipOutputStream(output).use { zip ->
            files.forEach { file ->
                val bytes = file.content.toByteArray(Charsets.UTF_8)
                require(bytes.size <= 32 * 1024)
                zip.putNextEntry(ZipEntry(file.path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }
}
