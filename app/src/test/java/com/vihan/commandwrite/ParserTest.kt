package com.vihan.commandwrite

/** Plain-assert tests; also runnable on the JVM without Android. */
object ParserTest {
    @JvmStatic
    fun main(args: Array<String>) {
        val known = setOf("fix", "formal", "translate", "direct", "client",
            "expand", "rephrase", "spark")
        fun eq(actual: Any?, expected: Any?, label: String) {
            check(actual == expected) { "$label: expected=$expected actual=$actual" }
            println("ok - $label")
        }
        eq(CommandParser.parse("cant come tommorow sorry @fix", known)?.body,
            "cant come tommorow sorry", "spaced")
        eq(CommandParser.parse("cant come tommorow sorry@fix", known)?.command,
            "fix", "joined")
        eq(CommandParser.parse("cant come tommorow sorry @FIX.", known)?.command,
            "fix", "case + punctuation")
        eq(CommandParser.parse("mail me at john@direct", known), null, "email guard")
        eq(CommandParser.parse("hello @unknown", known), null, "unknown command")
        eq(CommandParser.parse("hola amigo @translate hindi", known)?.argument,
            "hindi", "translate argument")
        eq(CommandParser.parse("hello world @fix now", known), null, "trailing words")
        eq(CommandParser.parse("send docs tomorrow @client", known)?.command,
            "client", "custom command")
        eq(CommandParser.parse("meeting moved to friday @expand", known)?.command,
            "expand", "expand alias spaced")
        eq(CommandParser.parse("meeting moved to friday@expand", known)?.command,
            "expand", "expand alias joined")
        eq(CommandParser.parse("this is not working @rephrase", known)?.command,
            "rephrase", "rephrase alias spaced")
        eq(CommandParser.parse("this is not working@rephrase", known)?.command,
            "rephrase", "rephrase alias joined")
        eq(CommandParser.parse("what is the capital of France @spark", known)?.command,
            "spark", "spark command")

        eq(ModelNames.normalize("models/gemini-2.5-flash"), "gemini-2.5-flash", "models/ prefix")
        eq(ModelNames.normalize("models/models/gemini-2.5-flash"), "gemini-2.5-flash", "double prefix")
        eq(ModelNames.normalize("gemini flash 3.5"), "gemini-3.5-flash", "spaces repair")
        eq(ModelNames.normalize("gemini_flash_3.5_lite"), "gemini-3.5-flash-lite", "underscore repair")
        eq(ModelNames.normalize(" \"gemini-2.5-flash-lite\" "), "gemini-2.5-flash-lite", "quotes")
        eq(ModelNames.normalize("not a model!!"), null, "invalid dropped")
        eq(ModelNames.parseList("models/gemini-2.5-flash, gemini flash 3.5, junk!!"),
            listOf("gemini-2.5-flash", "gemini-3.5-flash"), "list parse")
        println("ALL TESTS PASSED")
    }
}
