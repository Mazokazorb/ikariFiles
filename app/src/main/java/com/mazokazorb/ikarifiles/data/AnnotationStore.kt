package com.mazokazorb.ikarifiles.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class DocAnnotation(
    val id: String = UUID.randomUUID().toString(),
    val docPath: String,
    val locationIndex: Int,
    val locationLabel: String,
    val quote: String,
    val note: String,
    val colorHex: Long = 0xFFFFD54F,
    val createdAt: Long = System.currentTimeMillis()
)

/** Freehand highlight stroke stored in normalized 0..1 coordinates so it stays aligned across rotations. */
data class SavedStroke(
    val colorHex: Long,
    val points: List<Pair<Float, Float>>
)

object HighlightPalette {
    val colors: List<Pair<String, Long>> = listOf(
        "Amarelo" to 0xFFFFD54F,
        "Verde" to 0xFF69F0AE,
        "Azul" to 0xFF40C4FF,
        "Rosa" to 0xFFFF80AB,
        "Laranja" to 0xFFFFAB40
    )
}

class AnnotationStore(context: Context) {
    private val file = File(context.filesDir, "annotations.json")
    private val strokesFile = File(context.filesDir, "pdf_strokes.json")

    private fun readAll(): MutableList<DocAnnotation> {
        if (!file.exists()) return mutableListOf()
        return runCatching {
            val arr = JSONArray(file.readText())
            MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                DocAnnotation(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    docPath = o.optString("docPath"),
                    locationIndex = o.optInt("locationIndex", 0),
                    locationLabel = o.optString("locationLabel"),
                    quote = o.optString("quote"),
                    note = o.optString("note"),
                    colorHex = o.optLong("colorHex", 0xFFFFD54F),
                    createdAt = o.optLong("createdAt", 0L)
                )
            }
        }.getOrDefault(mutableListOf())
    }

    private fun writeAll(list: List<DocAnnotation>) {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject().apply {
                    put("id", a.id)
                    put("docPath", a.docPath)
                    put("locationIndex", a.locationIndex)
                    put("locationLabel", a.locationLabel)
                    put("quote", a.quote)
                    put("note", a.note)
                    put("colorHex", a.colorHex)
                    put("createdAt", a.createdAt)
                }
            )
        }
        runCatching { file.writeText(arr.toString()) }
    }

    fun getForDocument(docPath: String): List<DocAnnotation> =
        readAll()
            .filter { it.docPath == docPath }
            .sortedWith(compareBy<DocAnnotation> { it.locationIndex }.thenBy { it.createdAt })

    fun add(annotation: DocAnnotation): List<DocAnnotation> {
        val all = readAll()
        all.add(annotation)
        writeAll(all)
        return all.filter { it.docPath == annotation.docPath }
            .sortedWith(compareBy<DocAnnotation> { it.locationIndex }.thenBy { it.createdAt })
    }

    fun update(docPath: String, id: String, quote: String, note: String, colorHex: Long): List<DocAnnotation> {
        val all = readAll().map { a ->
            if (a.id == id) a.copy(quote = quote, note = note, colorHex = colorHex) else a
        }
        writeAll(all)
        return all.filter { it.docPath == docPath }
            .sortedWith(compareBy<DocAnnotation> { it.locationIndex }.thenBy { it.createdAt })
    }

    fun delete(docPath: String, id: String): List<DocAnnotation> {
        val all = readAll().filterNot { it.id == id }
        writeAll(all)
        return all.filter { it.docPath == docPath }
            .sortedWith(compareBy<DocAnnotation> { it.locationIndex }.thenBy { it.createdAt })
    }

    // === PERSISTENT PDF FREEHAND HIGHLIGHTER STROKES ===
    private fun readStrokesRoot(): JSONObject {
        if (!strokesFile.exists()) return JSONObject()
        return runCatching { JSONObject(strokesFile.readText()) }.getOrDefault(JSONObject())
    }

    fun getPdfStrokes(docPath: String, pageIndex: Int): List<SavedStroke> {
        val root = readStrokesRoot()
        val key = "$docPath#$pageIndex"
        val arr = root.optJSONArray(key) ?: return emptyList()
        return List(arr.length()) { i ->
            val obj = arr.getJSONObject(i)
            val color = obj.optLong("c", 0xFFFFD54F)
            val ptsArr = obj.optJSONArray("p") ?: JSONArray()
            val pts = mutableListOf<Pair<Float, Float>>()
            var j = 0
            while (j + 1 < ptsArr.length()) {
                pts.add(ptsArr.optDouble(j).toFloat() to ptsArr.optDouble(j + 1).toFloat())
                j += 2
            }
            SavedStroke(color, pts)
        }
    }

    fun savePdfStrokes(docPath: String, pageIndex: Int, strokes: List<SavedStroke>) {
        val root = readStrokesRoot()
        val key = "$docPath#$pageIndex"
        if (strokes.isEmpty()) {
            root.remove(key)
        } else {
            val arr = JSONArray()
            strokes.forEach { st ->
                val ptsArr = JSONArray()
                st.points.forEach { (x, y) ->
                    ptsArr.put(x.toDouble())
                    ptsArr.put(y.toDouble())
                }
                arr.put(
                    JSONObject().apply {
                        put("c", st.colorHex)
                        put("p", ptsArr)
                    }
                )
            }
            root.put(key, arr)
        }
        runCatching { strokesFile.writeText(root.toString()) }
    }

    fun exportMarkdown(docName: String, annotations: List<DocAnnotation>, isPt: Boolean): String {
        val sb = StringBuilder()
        sb.append("# ").append(if (isPt) "Anotações — " else "Annotations — ").append(docName).append("\n\n")
        annotations.forEach { a ->
            sb.append("## ").append(a.locationLabel).append("\n")
            if (a.quote.isNotBlank()) sb.append("> ").append(a.quote.replace("\n", " ")).append("\n\n")
            if (a.note.isNotBlank()) sb.append(a.note).append("\n\n")
        }
        return sb.toString().trim()
    }
}
