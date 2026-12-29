package java.util.regex

object Pattern { fun quote(s: String) = Regex.escape(s) }
