package com.unis.assistant

object AssistantSpeechText {
    private val markdownLink = Regex("""!?\[([^\]]*)]\([^)]*\)""")
    private val markdownReference = Regex("""!?\[([^\]]*)]\[[^\]]*]""")
    private val headingPrefix = Regex("""(?m)^[ \t]{0,3}#{1,6}[ \t]*""")
    private val quoteCharacters = Regex("""["“”„‟«»「」『』‹›]""")
    private val standaloneApostrophe = Regex("""(?<!\p{L})['‘]|['’](?!\p{L})""")
    private val formattingSymbols = Regex("""[*＊＃#_~`|]+""")
    private val bracketCharacters = Regex("""[\[\]{}()]""")
    private val htmlTags = Regex("""<[^>]*>""")
    private val urls = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val listPrefix = Regex("""(?m)^[ \t]*(?:[-+*•▪◦]|\d+[.)])[ \t]+""")
    private val whitespace = Regex("""[ \t]+""")
    private val repeatedBlankLines = Regex("""\n{3,}""")
    private val spaceBeforePunctuation = Regex("""[ \t]+([,.;:!?。！？])""")

    @JvmStatic
    fun clean(text: String?): String {
        if (text.isNullOrBlank()) return ""
        return text
            .replace(markdownLink, "$1")
            .replace(markdownReference, "$1")
            .replace(headingPrefix, "")
            .replace(listPrefix, "")
            .replace(Regex("""(?m)^[ \t]*>[ \t]?"""), "")
            .replace(Regex("""(?m)^[ \t]*```[^\n]*\n?"""), "")
            .replace(htmlTags, " ")
            .replace(urls, " ")
            .replace(quoteCharacters, "")
            .replace(standaloneApostrophe, "")
            .replace(formattingSymbols, "")
            .replace(bracketCharacters, " ")
            .replace(spaceBeforePunctuation, "$1")
            .replace(whitespace, " ")
            .replace(repeatedBlankLines, "\n\n")
            .trim()
    }
}
