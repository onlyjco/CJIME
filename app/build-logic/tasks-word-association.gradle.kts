import java.io.DataOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

// What follows a whole word (2026-11-16), for the association bar. The corpus table
// (assets/association/lccc-base-v1.bin) keys on the last one or two characters, so after a longer word the
// suggestions followed its last character only (厄尔尼诺 gave 曼 and 斯 of 诺曼, 诺斯, never 现象). The dictionary
// already knows what follows such a word: a longer entry that begins with it (厄尔尼诺现象). For every entry
// D = P + X with P itself an entry of two to four characters and X of one to six, a row P -> X is written with
// D's weight as its count and P's own weight plus the weights of all entries beginning with P as the total: the
// same count/total = P(continuation | context) scale as the corpus table. Two-character words the corpus table
// has a row for are left to it. Read by WordContinuationTable.kt.
// Size: rows below wordAssociationMinWeight are dropped, at most wordAssociationTop a word. At 100 and 4 the
// pinned dictionaries give about 116,000 words, 212,000 rows, 1.9 MB compressed (50: 170,000 words, 3.0 MB).
val wordAssociationRoot = layout.buildDirectory.dir("generated/word-association-assets/association")
val wordAssociationMinWeight = 100
val wordAssociationTop = 4

val prepareWordAssociations by tasks.registering {
    group = "build setup"
    description = "Write what follows whole words (association bar) from the bundled Chinese dictionaries"
    dependsOn("prepareChineseDictionaries")
    val dictionaries = layout.buildDirectory.dir("generated/chinese-assets/rime_ice/cn_dicts")
    val baseTable = file("src/main/assets/association/lccc-base-v1.bin")
    val baseCompletions = file("src/main/assets/association/lccc-base-v1.completions.gz")
    inputs.dir(dictionaries)
    inputs.file(baseTable)
    inputs.file(baseCompletions)
    inputs.property("wordContinuations", 3)
    inputs.property("minWeight", wordAssociationMinWeight)
    inputs.property("top", wordAssociationTop)
    outputs.dir(wordAssociationRoot)
    doLast {
        fun han(text: String) = text.isNotEmpty() && text.all { it in '一'..'鿿' }
        val weights = HashMap<String, Int>(1 shl 21)
        for (name in listOf("base", "ext", "tencent", "others")) {
            var body = false
            File(dictionaries.get().asFile, "$name.dict.yaml").forEachLine { line ->
                if (!body) { body = line.trim() == "..."; return@forEachLine }
                if (line.startsWith("#") || line.isBlank()) return@forEachLine
                val fields = line.split('\t')
                if (!han(fields[0])) return@forEachLine
                // Columns: text, code, weight (base, ext); text, weight (tencent); text and maybe a code (others).
                val last = fields.last()
                val weight = if (fields.size > 1 && last.length in 1..9 && last.all { it in '0'..'9' }) last.toInt() else 0
                if (weight > (weights[fields[0]] ?: -1)) weights[fields[0]] = weight
            }
        }
        val known = HashSet<String>()
        GZIPInputStream(baseTable.inputStream()).bufferedReader().useLines { lines ->
            lines.filterNot { it.startsWith("#") || it.isBlank() }.forEach { known.add(it.substringBefore('\t')) }
        }
        val rows = HashMap<String, MutableList<Pair<Int, String>>>()
        val totals = HashMap<String, Long>()
        for ((word, weight) in weights) {
            val length = word.length
            if (length < 3) continue
            for (size in 2..minOf(4, length - 1)) {
                if (length - size > 6) continue
                val head = word.substring(0, size)
                if (head !in weights || (size == 2 && head in known)) continue
                totals[head] = (totals[head] ?: 0L) + weight
                if (weight >= wordAssociationMinWeight) rows.getOrPut(head) { mutableListOf() }.add(weight to word.substring(size))
            }
        }
        val text = StringBuilder("# cyime-dict-word-continuations-v1\n")
        var candidates = 0
        for (head in rows.keys.sorted()) {
            val total = weights.getValue(head) + totals.getValue(head)
            val best = rows.getValue(head).sortedWith(compareBy<Pair<Int, String>>({ -it.first }, { it.second }))
            for ((weight, rest) in best.take(wordAssociationTop)) {
                text.append(head).append('\t').append(rest).append('\t').append(weight).append('\t').append(total).append('\n')
                candidates++
            }
        }
        // A changed dictionary layout (weights no longer read) would leave this nearly empty or several times larger.
        check(rows.size in 50_000..250_000 && candidates <= 500_000) { "Word continuations: ${rows.size} words, $candidates rows" }
        check(text.contains("\n厄尔尼诺\t现象\t")) { "Word continuations: 厄尔尼诺 -> 现象 is missing" }
        val output = File(wordAssociationRoot.get().asFile.apply { mkdirs() }, "dict-words-v1.gz")
        GZIPOutputStream(output.outputStream()).use { it.write(text.toString().toByteArray(Charsets.UTF_8)) }

        // 构建期预打包 lccc-base-v1.bin + lccc-base-v1.completions.gz 为定长二进制，
        // 与 BaseAssociationModel.build 逻辑逐比特一致，消除启动时 39 万个临时候选对象与分组 HashMap 峰值。
        val compMasks = HashMap<String, Int>()
        GZIPInputStream(baseCompletions.inputStream()).bufferedReader(Charsets.UTF_8).useLines { lines ->
            val it = lines.iterator()
            check(it.hasNext() && it.next().startsWith("# cyime-base-word-completions-v1")) { "Bad completions header" }
            it.forEach { line ->
                if (line.isBlank()) return@forEach
                val fields = line.split('\t')
                check(fields.size == 2)
                compMasks[fields[0]] = fields[1].toInt(16)
            }
        }
        val baseGroups = HashMap<String, MutableList<Pair<String, Float>>>(45_000)
        GZIPInputStream(baseTable.inputStream()).bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.filterNot { it.startsWith("#") || it.isBlank() }.forEach { line ->
                val fields = line.split('\t')
                check(fields.size == 4)
                val count = fields[2].toInt()
                val total = fields[3].toInt()
                baseGroups.getOrPut(fields[0]) { mutableListOf() }.add(fields[1] to (count.toFloat() / total))
            }
        }
        val sortedContexts = baseGroups.keys.toTypedArray().also { it.sort() }
        val totalCands = sortedContexts.sumOf { baseGroups.getValue(it).size }
        val ctxStart = IntArray(sortedContexts.size + 1)
        val ctxSb = StringBuilder(sortedContexts.size * 2)
        val rStart = IntArray(sortedContexts.size + 1)
        val rMask = IntArray(sortedContexts.size)
        val rNextShare = FloatArray(sortedContexts.size)
        val tStart = IntArray(totalCands + 1)
        val candScores = FloatArray(totalCands)
        val candSb = StringBuilder(totalCands * 2)
        var nextCand = 0
        sortedContexts.forEachIndexed { row, ctx ->
            ctxStart[row] = ctxSb.length
            ctxSb.append(ctx)
            val list = baseGroups.getValue(ctx)
            val fileMask = compMasks[ctx] ?: 0
            check(fileMask ushr list.size == 0)
            val order = list.indices.sortedByDescending { list[it].second }
            var mask = 0
            order.forEachIndexed { rank, fileIdx -> if (fileMask and (1 shl fileIdx) != 0) mask = mask or (1 shl rank) }
            rStart[row] = nextCand
            rMask[row] = mask
            var totalScore = 0.0
            var nextWordScore = 0.0
            order.forEachIndexed { rank, fileIdx ->
                val (candText, score) = list[fileIdx]
                tStart[nextCand] = candSb.length
                candSb.append(candText)
                candScores[nextCand] = score
                nextCand++
                totalScore += score.toDouble()
                if (mask and (1 shl rank) == 0) nextWordScore += score.toDouble()
            }
            rNextShare[row] = if (totalScore <= 0.0) 1f else (nextWordScore / totalScore).toFloat()
        }
        ctxStart[sortedContexts.size] = ctxSb.length
        rStart[sortedContexts.size] = nextCand
        tStart[totalCands] = candSb.length
        val packedOut = File(wordAssociationRoot.get().asFile, "lccc-base-v1.packed")
        java.io.DataOutputStream(java.io.BufferedOutputStream(packedOut.outputStream(), 65536)).use { dos ->
            dos.writeInt(0x43414D31) // "CAM1"
            dos.writeInt(sortedContexts.size)
            dos.writeInt(ctxSb.length)
            dos.writeInt(totalCands)
            dos.writeInt(candSb.length)
            for (i in 0 until ctxSb.length) dos.writeChar(ctxSb[i].code)
            for (v in ctxStart) dos.writeInt(v)
            for (v in rStart) dos.writeInt(v)
            for (v in rMask) dos.writeInt(v)
            for (v in rNextShare) dos.writeInt(java.lang.Float.floatToRawIntBits(v))
            for (i in 0 until candSb.length) dos.writeChar(candSb[i].code)
            for (v in tStart) dos.writeInt(v)
            for (v in candScores) dos.writeInt(java.lang.Float.floatToRawIntBits(v))
        }

        // 独立两字词表（供 LearningLexicon 与手写连写成词排序 HandwritingWords 共用）。
        val entries = weights.asSequence().filter { (word, weight) ->
            word.length == 2 && weight >= wordAssociationMinWeight
        }.map { (word, _) -> ((word[0] - '一') shl 16) or word[1].code }.sorted().toList()
        check(entries.isNotEmpty() && entries.size < 1_000_000)
        val lexicon = File(output.parentFile, "han-words-2-v1.bin")
        DataOutputStream(lexicon.outputStream().buffered()).use { data ->
            data.writeInt(entries.size)
            entries.forEach { data.writeInt(it) }
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(prepareWordAssociations) }
