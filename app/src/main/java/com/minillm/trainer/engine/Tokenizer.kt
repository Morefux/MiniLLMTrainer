package com.minillm.trainer.engine

import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.min

/**
 * 字符级 tokenizer：语料中出现的每个不同字符对应一个 token id。
 * 字符表可在后续加载新语料时扩充（配合 Transformer.resizeVocab）。
 */
class CharTokenizer(initial: List<Char>) {

    private val mutableChars = ArrayList(initial)
    val chars: List<Char> get() = mutableChars
    private val charToId = HashMap<Char, Int>(mutableChars.size * 2)

    init {
        mutableChars.forEachIndexed { i, c -> charToId[c] = i }
    }

    val vocabSize: Int get() = mutableChars.size

    fun encode(text: String): IntArray = IntArray(text.length) { i ->
        charToId[text[i]] ?: 0
    }

    fun decode(ids: IntArray): String {
        val sb = StringBuilder(ids.size)
        for (id in ids) {
            if (id in mutableChars.indices) sb.append(mutableChars[id])
        }
        return sb.toString()
    }

    fun decodeOne(id: Int): Char = if (id in mutableChars.indices) mutableChars[id] else '?'

    /**
     * 把文本中尚未收录的字符追加到词表，返回新增字符数。
     * 新增字符的 id 从当前词表末尾连续编号。
     */
    fun addCharacters(text: String): Int {
        val fresh = LinkedHashSet<Char>()
        for (c in text) if (!charToId.containsKey(c)) fresh.add(c)
        if (fresh.isEmpty()) return 0
        for (c in fresh) {
            charToId[c] = mutableChars.size
            mutableChars.add(c)
        }
        return fresh.size
    }

    fun save(out: DataOutputStream) {
        out.writeInt(mutableChars.size)
        for (c in mutableChars) {
            val bytes = c.toString().toByteArray(Charsets.UTF_8)
            out.writeInt(bytes.size)
            out.write(bytes)
        }
    }

    companion object {
        fun load(input: DataInputStream): CharTokenizer {
            val n = input.readInt()
            val list = ArrayList<Char>(n)
            repeat(n) {
                val len = input.readInt()
                val bytes = ByteArray(len)
                input.readFully(bytes)
                val s = String(bytes, Charsets.UTF_8)
                list.add(if (s.isNotEmpty()) s[0] else '?')
            }
            return CharTokenizer(list)
        }

        /** 从语料构建字符表，按出现频率排序，低频字符可截断到 maxVocab。 */
        fun fromCorpus(text: String, maxVocab: Int = 512): CharTokenizer {
            val counts = HashMap<Char, Int>()
            for (c in text) counts[c] = (counts[c] ?: 0) + 1
            val sorted = counts.entries.sortedByDescending { it.value }.map { it.key }
            return CharTokenizer(sorted.subList(0, min(sorted.size, maxVocab)))
        }

        /** 空白模型用的最小词表：单个占位字符。 */
        fun blank(): CharTokenizer = CharTokenizer(listOf('·'))
    }
}
