package com.example.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

enum class CodeTokenType(
    val colorHex: String,
    val colorInt: Int,
    val isBold: Boolean = false,
    val isItalic: Boolean = false
) {
    COMMENT("64748B", 0xFF64748B.toInt(), isItalic = true),
    DOC_COMMENT("94A3B8", 0xFF94A3B8.toInt(), isItalic = true),
    STRING("34D399", 0xFF34D399.toInt()),
    STRING_ESCAPE("FBBF24", 0xFFFBBF24.toInt(), isBold = true),
    REGEX("FB7185", 0xFFFB7185.toInt()),
    ANNOTATION("FCD34D", 0xFFFCD34D.toInt(), isBold = true),
    ATTRIBUTE("67E8F9", 0xFF67E8F9.toInt()),
    BOOLEAN("F87171", 0xFFF87171.toInt(), isBold = true),
    KEYWORD("C084FC", 0xFFC084FC.toInt(), isBold = true),
    CONTROL_FLOW("F472B6", 0xFFF472B6.toInt(), isBold = true),
    TYPE("38BDF8", 0xFF38BDF8.toInt()),
    FUNCTION("60A5FA", 0xFF60A5FA.toInt()),
    SELF_VAR("FDE68A", 0xFFFDE68A.toInt(), isItalic = true),
    NUMBER("FB923C", 0xFFFB923C.toInt()),
    OPERATOR("2DD4BF", 0xFF2DD4BF.toInt())
}

data class CodeTokenSpan(
    val start: Int,
    val endExclusive: Int,
    val type: CodeTokenType
)

class CodeHighlightVisualTransformation(
    private val language: String
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val highlighted = CodeHighlighter.highlight(text.text, language)
        return if (highlighted.text.length == text.text.length) {
            TransformedText(highlighted, OffsetMapping.Identity)
        } else {
            TransformedText(text, OffsetMapping.Identity)
        }
    }
}

private enum class LangFamily {
    KOTLIN,
    JAVA,
    PYTHON,
    JAVASCRIPT,
    TYPESCRIPT,
    HTML,
    CSS,
    SQL,
    JSON,
    C,
    CPP,
    CSHARP,
    RUST,
    SWIFT,
    GO,
    BASH,
    YAML,
    TOML,
    DART,
    PHP,
    RUBY,
    MARKDOWN,
    GENERIC
}

private data class CodeLanguageSpec(
    val family: LangFamily,
    val declarationKeywords: Set<String> = emptySet(),
    val controlFlowKeywords: Set<String> = emptySet(),
    val builtinTypes: Set<String> = emptySet(),
    val builtinFunctions: Set<String> = emptySet(),
    val booleanLiterals: Set<String> = setOf("true", "false", "null"),
    val selfVars: Set<String> = setOf("this", "super"),
    val supportsSlashSlashComment: Boolean = true,
    val supportsSlashStarComment: Boolean = true,
    val supportsNestedSlashStarComment: Boolean = false,
    val supportsHashComment: Boolean = false,
    val supportsHashDirective: Boolean = false,
    val supportsBacktickString: Boolean = false,
    val supportsTripleQuote: Boolean = false,
    val supportsDollarInterpInDoubleQuotes: Boolean = false,
    val supportsBraceInterpInBackticks: Boolean = false,
    val supportsRegexLiterals: Boolean = false,
    val supportsLifetimes: Boolean = false,
    val supportsRustMacros: Boolean = false,
    val supportsAtAnnotations: Boolean = true
)

object CodeHighlighter {

    val supportedLanguages = listOf(
        "kotlin", "java", "python", "javascript", "typescript",
        "html", "css", "sql", "json", "c++", "c", "c#", "rust",
        "swift", "go", "bash", "yaml", "dart", "php", "ruby", "markdown"
    )

    // Color constants aligned with CodeTokenType for Compose UI
    val ColorComment = Color(0xFF64748B)
    val ColorDocComment = Color(0xFF94A3B8)
    val ColorString = Color(0xFF34D399)
    val ColorStringEscape = Color(0xFFFBBF24)
    val ColorRegex = Color(0xFFFB7185)
    val ColorAnnotation = Color(0xFFFCD34D)
    val ColorAttribute = Color(0xFF67E8F9)
    val ColorBoolean = Color(0xFFF87171)
    val ColorKeyword = Color(0xFFC084FC)
    val ColorControlFlow = Color(0xFFF472B6)
    val ColorType = Color(0xFF38BDF8)
    val ColorFunction = Color(0xFF60A5FA)
    val ColorSelfVar = Color(0xFFFDE68A)
    val ColorNumber = Color(0xFFFB923C)
    val ColorOperator = Color(0xFF2DD4BF)

    private const val MAX_HIGHLIGHT_CHARS = 20_000

    private fun resolveFamily(language: String): LangFamily {
        return when (language.lowercase().trim()) {
            "kotlin", "kt", "kts" -> LangFamily.KOTLIN
            "java" -> LangFamily.JAVA
            "python", "py", "python3" -> LangFamily.PYTHON
            "javascript", "js", "jsx", "mjs", "cjs" -> LangFamily.JAVASCRIPT
            "typescript", "ts", "tsx" -> LangFamily.TYPESCRIPT
            "html", "htm", "xml", "svg", "xhtml" -> LangFamily.HTML
            "css", "scss", "sass", "less" -> LangFamily.CSS
            "sql", "mysql", "postgres", "postgresql", "sqlite", "plsql" -> LangFamily.SQL
            "json", "jsonc", "json5" -> LangFamily.JSON
            "c", "h" -> LangFamily.C
            "cpp", "c++", "cc", "cxx", "hpp", "hh" -> LangFamily.CPP
            "c#", "cs", "csharp" -> LangFamily.CSHARP
            "rust", "rs" -> LangFamily.RUST
            "swift" -> LangFamily.SWIFT
            "go", "golang" -> LangFamily.GO
            "bash", "sh", "zsh", "shell", "fish" -> LangFamily.BASH
            "yaml", "yml" -> LangFamily.YAML
            "toml" -> LangFamily.TOML
            "dart" -> LangFamily.DART
            "php" -> LangFamily.PHP
            "ruby", "rb" -> LangFamily.RUBY
            "markdown", "md" -> LangFamily.MARKDOWN
            else -> LangFamily.GENERIC
        }
    }

    private val kotlinSpec = CodeLanguageSpec(
        family = LangFamily.KOTLIN,
        declarationKeywords = setOf(
            "package", "import", "fun", "val", "var", "class", "interface", "object",
            "enum", "data", "sealed", "annotation", "typealias", "constructor", "init",
            "companion", "by", "where", "in", "out", "reified", "vararg", "crossinline",
            "noinline", "inline", "infix", "operator", "tailrec", "external", "expect",
            "actual", "public", "private", "protected", "internal", "open", "final",
            "abstract", "override", "lateinit", "const", "suspend", "get", "set",
            "field", "value", "inner"
        ),
        controlFlowKeywords = setOf(
            "if", "else", "when", "for", "while", "do", "return", "break", "continue",
            "try", "catch", "finally", "throw", "is", "as"
        ),
        builtinTypes = setOf(
            "String", "Int", "Long", "Double", "Float", "Boolean", "Char", "Byte",
            "Short", "Unit", "Nothing", "Any", "List", "MutableList", "Map",
            "MutableMap", "Set", "MutableSet", "Collection", "Iterable", "Sequence",
            "Array", "IntArray", "LongArray", "FloatArray", "Pair", "Triple",
            "Result", "Flow", "StateFlow", "MutableStateFlow", "SharedFlow",
            "CoroutineScope", "Job", "Deferred", "Modifier", "Color", "Text",
            "Column", "Row", "Box", "Surface", "Scaffold", "ViewModel"
        ),
        builtinFunctions = setOf(
            "println", "print", "listOf", "mutableListOf", "mapOf", "mutableMapOf",
            "setOf", "mutableSetOf", "arrayOf", "emptyList", "emptyMap", "remember",
            "mutableStateOf", "derivedStateOf", "LaunchedEffect", "DisposableEffect",
            "let", "apply", "also", "run", "with", "takeIf", "takeUnless", "repeat",
            "error", "TODO", "require", "check", "launch", "async", "withContext",
            "collect", "collectAsState", "map", "filter", "forEach", "fold", "reduce"
        ),
        booleanLiterals = setOf("true", "false", "null"),
        selfVars = setOf("this", "super", "it"),
        supportsNestedSlashStarComment = true,
        supportsTripleQuote = true,
        supportsDollarInterpInDoubleQuotes = true
    )

    private val javaSpec = CodeLanguageSpec(
        family = LangFamily.JAVA,
        declarationKeywords = setOf(
            "package", "import", "class", "interface", "enum", "record", "extends",
            "implements", "void", "public", "private", "protected", "static", "final",
            "abstract", "synchronized", "volatile", "transient", "native", "strictfp",
            "sealed", "permits", "new", "instanceof", "var", "assert"
        ),
        controlFlowKeywords = setOf(
            "if", "else", "switch", "case", "default", "for", "while", "do",
            "break", "continue", "return", "try", "catch", "finally", "throw",
            "throws", "yield"
        ),
        builtinTypes = setOf(
            "boolean", "byte", "short", "int", "long", "float", "double", "char",
            "String", "Object", "Integer", "Long", "Double", "Float", "Boolean",
            "Character", "List", "ArrayList", "LinkedList", "Map", "HashMap",
            "Set", "HashSet", "Optional", "Stream", "CompletableFuture", "System",
            "Math", "Exception", "RuntimeException", "Thread", "Runnable"
        ),
        builtinFunctions = setOf("println", "print", "printf", "format", "valueOf", "of"),
        booleanLiterals = setOf("true", "false", "null"),
        selfVars = setOf("this", "super"),
        supportsTripleQuote = true
    )

    private val pythonSpec = CodeLanguageSpec(
        family = LangFamily.PYTHON,
        declarationKeywords = setOf(
            "def", "class", "import", "from", "as", "lambda", "global", "nonlocal",
            "del", "pass", "with", "is", "in", "not", "and", "or", "async"
        ),
        controlFlowKeywords = setOf(
            "if", "elif", "else", "for", "while", "break", "continue", "return",
            "yield", "try", "except", "finally", "raise", "assert", "match", "case",
            "await"
        ),
        builtinTypes = setOf(
            "int", "float", "str", "bool", "list", "dict", "set", "tuple", "bytes",
            "bytearray", "object", "type", "complex", "frozenset", "slice", "Any",
            "Optional", "Union", "List", "Dict", "Set", "Tuple", "Callable",
            "Exception", "ValueError", "TypeError", "KeyError"
        ),
        builtinFunctions = setOf(
            "print", "len", "range", "enumerate", "zip", "map", "filter", "sorted",
            "reversed", "sum", "min", "max", "abs", "round", "open", "isinstance",
            "issubclass", "hasattr", "getattr", "setattr", "input", "id", "repr",
            "format", "any", "all", "dir", "vars", "chr", "ord", "hex", "bin"
        ),
        booleanLiterals = setOf("True", "False", "None", "Ellipsis", "NotImplemented"),
        selfVars = setOf("self", "cls", "super"),
        supportsSlashSlashComment = false,
        supportsSlashStarComment = false,
        supportsHashComment = true,
        supportsTripleQuote = true
    )

    private val jsTsSpec = CodeLanguageSpec(
        family = LangFamily.JAVASCRIPT,
        declarationKeywords = setOf(
            "function", "var", "let", "const", "class", "extends", "implements",
            "interface", "type", "enum", "namespace", "module", "declare",
            "abstract", "public", "private", "protected", "readonly", "static",
            "override", "import", "export", "from", "as", "default", "new",
            "typeof", "instanceof", "keyof", "infer", "in", "of", "delete",
            "void", "get", "set", "async", "satisfies"
        ),
        controlFlowKeywords = setOf(
            "if", "else", "switch", "case", "for", "while", "do", "break",
            "continue", "return", "try", "catch", "finally", "throw", "await",
            "yield", "debugger"
        ),
        builtinTypes = setOf(
            "string", "number", "boolean", "any", "unknown", "never", "object",
            "symbol", "bigint", "Array", "Promise", "Record", "Partial",
            "Required", "Readonly", "Pick", "Omit", "Map", "Set", "WeakMap",
            "Date", "RegExp", "Error", "JSON", "Math", "Number", "String",
            "Boolean", "Object", "Function", "HTMLElement", "React", "FC"
        ),
        builtinFunctions = setOf(
            "log", "warn", "error", "fetch", "setTimeout", "setInterval",
            "clearTimeout", "parseInt", "parseFloat", "isNaN", "require",
            "useState", "useEffect", "useMemo", "useCallback", "useRef",
            "map", "filter", "reduce", "forEach", "find", "some", "every"
        ),
        booleanLiterals = setOf("true", "false", "null", "undefined", "NaN", "Infinity"),
        selfVars = setOf("this", "super", "arguments", "globalThis", "window", "document", "console", "process"),
        supportsBacktickString = true,
        supportsBraceInterpInBackticks = true,
        supportsRegexLiterals = true
    )

    private val cCppSpec = CodeLanguageSpec(
        family = LangFamily.CPP,
        declarationKeywords = setOf(
            "auto", "const", "constexpr", "consteval", "constinit", "decltype",
            "enum", "struct", "class", "union", "namespace", "using", "typedef",
            "template", "typename", "virtual", "override", "final", "explicit",
            "friend", "inline", "extern", "static", "register", "volatile",
            "mutable", "public", "private", "protected", "new", "delete",
            "sizeof", "alignof", "noexcept", "operator", "concept", "requires"
        ),
        controlFlowKeywords = setOf(
            "if", "else", "switch", "case", "default", "for", "while", "do",
            "break", "continue", "return", "goto", "try", "catch", "throw",
            "co_await", "co_yield", "co_return"
        ),
        builtinTypes = setOf(
            "void", "bool", "char", "short", "int", "long", "float", "double",
            "signed", "unsigned", "wchar_t", "char8_t", "char16_t", "char32_t",
            "size_t", "ptrdiff_t", "int8_t", "int16_t", "int32_t", "int64_t",
            "uint8_t", "uint16_t", "uint32_t", "uint64_t", "std", "string",
            "string_view", "vector", "map", "unordered_map", "set", "pair",
            "tuple", "unique_ptr", "shared_ptr", "optional", "variant", "FILE"
        ),
        builtinFunctions = setOf(
            "printf", "scanf", "fprintf", "sprintf", "snprintf", "malloc",
            "calloc", "realloc", "free", "memcpy", "memset", "strlen", "strcmp",
            "cout", "cin", "cerr", "endl", "make_unique", "make_shared", "move",
            "forward", "push_back", "emplace_back", "begin", "end", "size"
        ),
        booleanLiterals = setOf("true", "false", "nullptr", "NULL"),
        selfVars = setOf("this"),
        supportsHashDirective = true,
        supportsAtAnnotations = false
    )

    private val csharpSpec = CodeLanguageSpec(
        family = LangFamily.CSHARP,
        declarationKeywords = setOf(
            "namespace", "using", "class", "struct", "interface", "record",
            "enum", "delegate", "event", "public", "private", "protected",
            "internal", "static", "readonly", "const", "volatile", "virtual",
            "override", "abstract", "sealed", "partial", "extern", "unsafe",
            "fixed", "new", "var", "dynamic", "params", "ref", "out", "in",
            "is", "as", "typeof", "nameof", "sizeof", "stackalloc", "get",
            "set", "init", "async"
        ),
        controlFlowKeywords = setOf(
            "if", "else", "switch", "case", "default", "for", "foreach",
            "while", "do", "break", "continue", "return", "yield", "try",
            "catch", "finally", "throw", "await", "lock", "when"
        ),
        builtinTypes = setOf(
            "void", "bool", "byte", "sbyte", "char", "decimal", "double",
            "float", "int", "uint", "long", "ulong", "short", "ushort",
            "object", "string", "Task", "ValueTask", "List", "Dictionary",
            "IEnumerable", "IQueryable", "Action", "Func", "Console", "Math",
            "StringBuilder", "Exception", "Guid", "DateTime"
        ),
        builtinFunctions = setOf("WriteLine", "Write", "ReadLine", "Parse", "TryParse", "ToString", "Select", "Where", "FirstOrDefault"),
        booleanLiterals = setOf("true", "false", "null"),
        selfVars = setOf("this", "base", "value"),
        supportsHashDirective = true,
        supportsAtAnnotations = false
    )

    private val rustSpec = CodeLanguageSpec(
        family = LangFamily.RUST,
        declarationKeywords = setOf(
            "fn", "let", "mut", "const", "static", "struct", "enum", "trait",
            "impl", "type", "where", "mod", "use", "pub", "crate", "as", "dyn",
            "ref", "move", "unsafe", "extern", "async"
        ),
        controlFlowKeywords = setOf(
            "if", "else", "match", "loop", "while", "for", "in", "break",
            "continue", "return", "await"
        ),
        builtinTypes = setOf(
            "i8", "i16", "i32", "i64", "i128", "isize", "u8", "u16", "u32",
            "u64", "u128", "usize", "f32", "f64", "bool", "char", "str",
            "String", "Vec", "Option", "Result", "Box", "Rc", "Arc", "Cell",
            "RefCell", "HashMap", "HashSet", "BTreeMap", "BTreeSet", "Self"
        ),
        builtinFunctions = setOf("drop", "unwrap", "expect", "clone", "into", "from", "iter", "collect", "map", "filter"),
        booleanLiterals = setOf("true", "false", "Some", "None", "Ok", "Err"),
        selfVars = setOf("self", "super"),
        supportsNestedSlashStarComment = true,
        supportsLifetimes = true,
        supportsRustMacros = true,
        supportsAtAnnotations = false
    )

    private val swiftSpec = CodeLanguageSpec(
        family = LangFamily.SWIFT,
        declarationKeywords = setOf(
            "func", "let", "var", "class", "struct", "enum", "protocol",
            "extension", "typealias", "associatedtype", "init", "deinit",
            "subscript", "operator", "precedencegroup", "import", "public",
            "private", "fileprivate", "internal", "open", "static", "final",
            "override", "mutating", "nonmutating", "lazy", "weak", "unowned",
            "inout", "async", "throws", "rethrows", "some", "any", "is", "as",
            "get", "set", "willSet", "didSet"
        ),
        controlFlowKeywords = setOf(
            "if", "else", "guard", "switch", "case", "default", "for", "in",
            "while", "repeat", "break", "continue", "return", "fallthrough",
            "defer", "do", "try", "catch", "throw", "await", "where"
        ),
        builtinTypes = setOf(
            "Int", "UInt", "Double", "Float", "Bool", "String", "Character",
            "Array", "Dictionary", "Set", "Optional", "Result", "Void", "Any",
            "AnyObject", "Self", "View", "Never", "Error", "Date", "URL", "Data"
        ),
        builtinFunctions = setOf("print", "debugPrint", "fatalError", "precondition", "assert", "min", "max", "map", "compactMap", "filter"),
        booleanLiterals = setOf("true", "false", "nil"),
        selfVars = setOf("self", "super"),
        supportsNestedSlashStarComment = true,
        supportsTripleQuote = true,
        supportsHashDirective = true
    )

    private val goSpec = CodeLanguageSpec(
        family = LangFamily.GO,
        declarationKeywords = setOf(
            "package", "import", "func", "var", "const", "type", "struct",
            "interface", "map", "chan"
        ),
        controlFlowKeywords = setOf(
            "if", "else", "switch", "case", "default", "select", "for",
            "range", "break", "continue", "return", "goto", "fallthrough",
            "defer", "go"
        ),
        builtinTypes = setOf(
            "bool", "string", "int", "int8", "int16", "int32", "int64",
            "uint", "uint8", "uint16", "uint32", "uint64", "uintptr",
            "byte", "rune", "float32", "float64", "complex64", "complex128",
            "error", "any", "comparable", "Context"
        ),
        builtinFunctions = setOf(
            "make", "new", "len", "cap", "append", "copy", "close", "delete",
            "complex", "real", "imag", "panic", "recover", "print", "println",
            "Println", "Printf", "Sprintf", "Errorf"
        ),
        booleanLiterals = setOf("true", "false", "nil", "iota"),
        selfVars = emptySet(),
        supportsBacktickString = true,
        supportsAtAnnotations = false
    )

    private val dartSpec = CodeLanguageSpec(
        family = LangFamily.DART,
        declarationKeywords = setOf(
            "void", "var", "final", "const", "late", "class", "extends",
            "implements", "with", "mixin", "enum", "typedef", "import",
            "export", "part", "library", "show", "hide", "as", "is",
            "required", "covariant", "external", "factory", "operator",
            "static", "abstract", "sealed", "base", "interface", "get", "set",
            "async", "sync"
        ),
        controlFlowKeywords = setOf(
            "if", "else", "for", "while", "do", "switch", "case", "default",
            "break", "continue", "return", "try", "catch", "on", "finally",
            "throw", "rethrow", "await", "yield", "assert"
        ),
        builtinTypes = setOf(
            "String", "int", "double", "num", "bool", "dynamic", "Object",
            "Never", "List", "Map", "Set", "Iterable", "Future", "Stream",
            "Widget", "StatelessWidget", "StatefulWidget", "BuildContext",
            "State", "Color", "EdgeInsets", "Duration", "DateTime"
        ),
        builtinFunctions = setOf("print", "debugPrint", "setState", "runApp", "Future", "Stream"),
        booleanLiterals = setOf("true", "false", "null"),
        selfVars = setOf("this", "super"),
        supportsTripleQuote = true,
        supportsDollarInterpInDoubleQuotes = true
    )

    private val phpSpec = CodeLanguageSpec(
        family = LangFamily.PHP,
        declarationKeywords = setOf(
            "function", "fn", "class", "interface", "trait", "enum", "extends",
            "implements", "namespace", "use", "public", "private", "protected",
            "static", "final", "abstract", "readonly", "const", "var", "new",
            "clone", "instanceof", "declare", "global", "echo", "print",
            "require", "require_once", "include", "include_once", "as"
        ),
        controlFlowKeywords = setOf(
            "if", "elseif", "else", "endif", "switch", "case", "default",
            "endswitch", "match", "for", "foreach", "while", "do", "break",
            "continue", "return", "yield", "try", "catch", "finally", "throw"
        ),
        builtinTypes = setOf(
            "array", "string", "int", "float", "bool", "object", "iterable",
            "callable", "mixed", "void", "never", "self", "parent", "PDO",
            "DateTime", "Exception", "Throwable"
        ),
        builtinFunctions = setOf(
            "count", "strlen", "str_replace", "explode", "implode", "array_map",
            "array_filter", "array_merge", "in_array", "isset", "empty",
            "json_encode", "json_decode", "var_dump", "print_r", "sprintf"
        ),
        booleanLiterals = setOf("true", "false", "null", "TRUE", "FALSE", "NULL"),
        selfVars = setOf("this", "self", "parent", "static"),
        supportsHashComment = true,
        supportsDollarInterpInDoubleQuotes = true,
        supportsAtAnnotations = false
    )

    private val rubySpec = CodeLanguageSpec(
        family = LangFamily.RUBY,
        declarationKeywords = setOf(
            "def", "end", "class", "module", "attr_reader", "attr_writer",
            "attr_accessor", "require", "require_relative", "include", "extend",
            "prepend", "alias", "defined?", "and", "or", "not", "lambda", "proc"
        ),
        controlFlowKeywords = setOf(
            "if", "elsif", "else", "unless", "case", "when", "while", "until",
            "for", "in", "do", "begin", "rescue", "ensure", "raise", "return",
            "break", "next", "redo", "retry", "yield"
        ),
        builtinTypes = setOf(
            "String", "Integer", "Float", "Array", "Hash", "Symbol", "Object",
            "Class", "Module", "Struct", "Enumerable", "Time", "Date", "Regexp",
            "StandardError", "Exception", "Proc", "IO", "File"
        ),
        builtinFunctions = setOf("puts", "print", "p", "gets", "map", "select", "reject", "each", "reduce", "tap"),
        booleanLiterals = setOf("true", "false", "nil"),
        selfVars = setOf("self", "super"),
        supportsSlashSlashComment = false,
        supportsSlashStarComment = false,
        supportsHashComment = true,
        supportsDollarInterpInDoubleQuotes = true,
        supportsAtAnnotations = false
    )

    private val genericSpec = CodeLanguageSpec(
        family = LangFamily.GENERIC,
        declarationKeywords = setOf(
            "fun", "val", "var", "class", "interface", "object", "def", "let",
            "const", "function", "public", "private", "protected", "static",
            "void", "int", "float", "double", "boolean", "import", "package",
            "fn", "mut", "impl", "struct", "enum", "type", "in", "is", "as",
            "async", "from", "export"
        ),
        controlFlowKeywords = setOf(
            "if", "else", "elif", "when", "switch", "case", "default", "for",
            "while", "do", "match", "return", "break", "continue", "try",
            "catch", "finally", "throw", "await", "yield"
        ),
        builtinTypes = setOf(
            "String", "Int", "Boolean", "Float", "Double", "Long", "List",
            "Map", "Set", "Array", "Unit", "Any", "Nothing", "Promise",
            "Observable", "Task", "Note", "Habit", "Object"
        ),
        builtinFunctions = setOf("print", "println", "log", "map", "filter", "reduce"),
        booleanLiterals = setOf("true", "false", "null", "True", "False", "None", "nil", "undefined"),
        selfVars = setOf("this", "super", "self"),
        supportsHashComment = true,
        supportsBacktickString = true
    )

    private fun specForFamily(family: LangFamily): CodeLanguageSpec = when (family) {
        LangFamily.KOTLIN -> kotlinSpec
        LangFamily.JAVA -> javaSpec
        LangFamily.PYTHON -> pythonSpec
        LangFamily.JAVASCRIPT, LangFamily.TYPESCRIPT -> jsTsSpec
        LangFamily.C, LangFamily.CPP -> cCppSpec
        LangFamily.CSHARP -> csharpSpec
        LangFamily.RUST -> rustSpec
        LangFamily.SWIFT -> swiftSpec
        LangFamily.GO -> goSpec
        LangFamily.DART -> dartSpec
        LangFamily.PHP -> phpSpec
        LangFamily.RUBY -> rubySpec
        else -> genericSpec
    }

    /**
     * Produces sorted, non-overlapping syntax spans resolved using language-specific lexical rules.
     */
    fun tokenize(code: String, language: String = "kotlin"): List<CodeTokenSpan> {
        if (code.isEmpty()) return emptyList()
        val target = if (code.length > MAX_HIGHLIGHT_CHARS) code.substring(0, MAX_HIGHLIGHT_CHARS) else code
        val family = resolveFamily(language)
        return when (family) {
            LangFamily.HTML -> tokenizeHtml(target)
            LangFamily.CSS -> tokenizeCss(target)
            LangFamily.SQL -> tokenizeSql(target)
            LangFamily.JSON -> tokenizeJson(target)
            LangFamily.BASH -> tokenizeBash(target)
            LangFamily.YAML, LangFamily.TOML -> tokenizeConfig(target, family == LangFamily.TOML)
            LangFamily.MARKDOWN -> tokenizeMarkdown(target)
            else -> tokenizeProcedural(target, specForFamily(family))
        }
    }

    fun highlight(code: String, language: String = "kotlin"): AnnotatedString {
        if (code.isEmpty()) return AnnotatedString("")
        return try {
            val spans = tokenize(code, language)
            buildAnnotatedString {
                append(code)
                for (span in spans) {
                    val s = span.start.coerceIn(0, code.length)
                    val e = span.endExclusive.coerceIn(s, code.length)
                    if (s >= e) continue
                    addStyle(
                        SpanStyle(
                            color = colorForToken(span.type),
                            fontWeight = if (span.type.isBold) FontWeight.Bold else null,
                            fontStyle = if (span.type.isItalic) FontStyle.Italic else null
                        ),
                        s,
                        e
                    )
                }
            }
        } catch (_: Throwable) {
            AnnotatedString(code)
        }
    }

    fun colorForToken(type: CodeTokenType): Color = when (type) {
        CodeTokenType.COMMENT -> ColorComment
        CodeTokenType.DOC_COMMENT -> ColorDocComment
        CodeTokenType.STRING -> ColorString
        CodeTokenType.STRING_ESCAPE -> ColorStringEscape
        CodeTokenType.REGEX -> ColorRegex
        CodeTokenType.ANNOTATION -> ColorAnnotation
        CodeTokenType.ATTRIBUTE -> ColorAttribute
        CodeTokenType.BOOLEAN -> ColorBoolean
        CodeTokenType.KEYWORD -> ColorKeyword
        CodeTokenType.CONTROL_FLOW -> ColorControlFlow
        CodeTokenType.TYPE -> ColorType
        CodeTokenType.FUNCTION -> ColorFunction
        CodeTokenType.SELF_VAR -> ColorSelfVar
        CodeTokenType.NUMBER -> ColorNumber
        CodeTokenType.OPERATOR -> ColorOperator
    }

    // ==================== PROCEDURAL / OOP / SCRIPT SCANNER ====================

    private fun tokenizeProcedural(s: String, spec: CodeLanguageSpec): List<CodeTokenSpan> {
        val n = s.length
        val spans = ArrayList<CodeTokenSpan>(n / 6 + 8)
        var i = 0
        var lastToken = ""

        fun emit(start: Int, end: Int, type: CodeTokenType) {
            if (start < end && start >= 0 && end <= n) {
                spans.add(CodeTokenSpan(start, end, type))
            }
        }

        while (i < n) {
            val c = s[i]

            if (c.isWhitespace()) {
                i++
                continue
            }

            // 1. PHP open/close tags <?php, <?=, ?>
            if (spec.family == LangFamily.PHP) {
                if (s.startsWith("<?php", i, ignoreCase = true)) {
                    emit(i, i + 5, CodeTokenType.ANNOTATION)
                    i += 5
                    lastToken = "<?php"
                    continue
                }
                if (s.startsWith("<?=", i) || s.startsWith("<?", i) || s.startsWith("?>", i)) {
                    val len = if (s.startsWith("<?=", i)) 3 else 2
                    emit(i, i + len, CodeTokenType.ANNOTATION)
                    i += len
                    lastToken = "?>"
                    continue
                }
            }

            // 2. Ruby =begin ... =end block comments
            if (spec.family == LangFamily.RUBY && c == '=' && isAtLineStart(s, i) && s.startsWith("=begin", i)) {
                var end = i + 6
                while (end < n) {
                    if (s[end] == '\n') {
                        if (end + 1 < n && s.startsWith("=end", end + 1)) {
                            end += 5
                            while (end < n && s[end] != '\n') end++
                            break
                        }
                    }
                    end++
                }
                emit(i, end, CodeTokenType.DOC_COMMENT)
                i = end
                continue
            }

            // 3. Slash comments: //, ///, /* */, /** */
            if (c == '/' && i + 1 < n) {
                val next = s[i + 1]
                if (next == '/' && spec.supportsSlashSlashComment) {
                    val isDoc = (i + 2 < n && s[i + 2] == '/') || (spec.family == LangFamily.RUST && i + 2 < n && s[i + 2] == '!')
                    var end = i + 2
                    while (end < n && s[end] != '\n') end++
                    emit(i, end, if (isDoc) CodeTokenType.DOC_COMMENT else CodeTokenType.COMMENT)
                    i = end
                    continue
                }
                if (next == '*' && spec.supportsSlashStarComment) {
                    val isDoc = i + 2 < n && s[i + 2] == '*' && !(i + 3 < n && s[i + 3] == '/')
                    var end = i + 2
                    var depth = 1
                    while (end < n && depth > 0) {
                        if (spec.supportsNestedSlashStarComment && s[end] == '/' && end + 1 < n && s[end + 1] == '*') {
                            depth++
                            end += 2
                        } else if (s[end] == '*' && end + 1 < n && s[end + 1] == '/') {
                            depth--
                            end += 2
                        } else {
                            end++
                        }
                    }
                    emit(i, end, if (isDoc) CodeTokenType.DOC_COMMENT else CodeTokenType.COMMENT)
                    i = end
                    continue
                }
                // JS/TS Regex literal /pattern/flags
                if (spec.supportsRegexLiterals && isRegexAllowedAfter(lastToken)) {
                    val regexEnd = scanJsRegexLiteral(s, i)
                    if (regexEnd > i) {
                        emit(i, regexEnd, CodeTokenType.REGEX)
                        i = regexEnd
                        lastToken = "/"
                        continue
                    }
                }
            }

            // 4. Hash (#) handling by language
            if (c == '#') {
                // Rust attributes #[derive(...)] or #![allow(...)]
                if (spec.family == LangFamily.RUST &&
                    ((i + 1 < n && s[i + 1] == '[') || (i + 2 < n && s[i + 1] == '!' && s[i + 2] == '['))
                ) {
                    val close = findBalancedBracketEnd(s, if (s[i + 1] == '[') i + 1 else i + 2, '[', ']')
                    emit(i, close, CodeTokenType.ANNOTATION)
                    i = close
                    lastToken = "]"
                    continue
                }
                // C/C++/C#/Swift preprocessor directives (#include, #define, #region, #if)
                if (spec.supportsHashDirective && isOnlyHorizontalSpaceBeforeOnLine(s, i)) {
                    var dirEnd = i + 1
                    while (dirEnd < n && (s[dirEnd] == ' ' || s[dirEnd] == '\t')) dirEnd++
                    while (dirEnd < n && (s[dirEnd].isLetterOrDigit() || s[dirEnd] == '_')) dirEnd++
                    val directive = s.substring(i, dirEnd).replace(" ", "").replace("\t", "")
                    emit(i, dirEnd, CodeTokenType.ANNOTATION)
                    i = dirEnd
                    // Highlight <header.h> after #include as STRING
                    if (directive == "#include" || directive == "#import") {
                        while (i < n && (s[i] == ' ' || s[i] == '\t')) i++
                        if (i < n && s[i] == '<') {
                            var hdrEnd = i + 1
                            while (hdrEnd < n && s[hdrEnd] != '>' && s[hdrEnd] != '\n') hdrEnd++
                            if (hdrEnd < n && s[hdrEnd] == '>') hdrEnd++
                            emit(i, hdrEnd, CodeTokenType.STRING)
                            i = hdrEnd
                        }
                    }
                    lastToken = directive
                    continue
                }
                // Python / Ruby / PHP / Generic # comment
                if (spec.supportsHashComment) {
                    var end = i + 1
                    while (end < n && s[end] != '\n') end++
                    val isShebang = i == 0 && s.startsWith("#!")
                    emit(i, end, if (isShebang) CodeTokenType.ANNOTATION else CodeTokenType.COMMENT)
                    i = end
                    continue
                }
            }

            // 5. Rust raw strings: r#"..."#, r"...", b"..."
            if (spec.family == LangFamily.RUST && (c == 'r' || c == 'b') && i + 1 < n) {
                val rustRawEnd = tryScanRustRawString(s, i)
                if (rustRawEnd > i) {
                    emit(i, rustRawEnd, CodeTokenType.STRING)
                    i = rustRawEnd
                    lastToken = "\""
                    continue
                }
            }

            // 6. Python prefixed strings: f"...", r"...", b"...", u"...", fr"...", rf"..."
            if (spec.family == LangFamily.PYTHON && isPythonStringPrefix(s, i)) {
                val prefixLen = if (i + 2 < n && (s[i + 1] == 'r' || s[i + 1] == 'f' || s[i + 1] == 'R' || s[i + 1] == 'F') && (s[i + 2] == '"' || s[i + 2] == '\'')) 2 else 1
                val prefixLower = s.substring(i, i + prefixLen).lowercase()
                val quoteChar = s[i + prefixLen]
                val isTriple = i + prefixLen + 2 < n && s[i + prefixLen + 1] == quoteChar && s[i + prefixLen + 2] == quoteChar
                emit(i, i + prefixLen, CodeTokenType.STRING)
                i += prefixLen
                i = scanStringWithSegments(
                    s = s,
                    start = i,
                    quoteChar = quoteChar,
                    isTriple = isTriple,
                    isRaw = 'r' in prefixLower,
                    supportsDollarInterp = false,
                    supportsBraceInterp = 'f' in prefixLower,
                    supportsSwiftParenInterp = false,
                    defaultType = CodeTokenType.STRING,
                    emit = ::emit
                )
                lastToken = "\""
                continue
            }

            // 7. C# interpolated / verbatim strings: $"...", @"...", $@"..."
            if (spec.family == LangFamily.CSHARP) {
                if ((c == '$' || c == '@') && i + 1 < n && s[i + 1] == '"') {
                    val isInterp = c == '$'
                    val isVerbatim = c == '@'
                    emit(i, i + 1, CodeTokenType.STRING)
                    i++
                    i = scanStringWithSegments(
                        s = s,
                        start = i,
                        quoteChar = '"',
                        isTriple = false,
                        isRaw = isVerbatim,
                        supportsDollarInterp = false,
                        supportsBraceInterp = isInterp,
                        supportsSwiftParenInterp = false,
                        defaultType = CodeTokenType.STRING,
                        emit = ::emit
                    )
                    lastToken = "\""
                    continue
                }
                if (i + 2 < n && ((c == '$' && s[i + 1] == '@') || (c == '@' && s[i + 1] == '$')) && s[i + 2] == '"') {
                    emit(i, i + 2, CodeTokenType.STRING)
                    i += 2
                    i = scanStringWithSegments(
                        s = s,
                        start = i,
                        quoteChar = '"',
                        isTriple = false,
                        isRaw = true,
                        supportsDollarInterp = false,
                        supportsBraceInterp = true,
                        supportsSwiftParenInterp = false,
                        defaultType = CodeTokenType.STRING,
                        emit = ::emit
                    )
                    lastToken = "\""
                    continue
                }
            }

            // 8. Triple-quoted strings ("""...""" or '''...''')
            if (spec.supportsTripleQuote && (c == '"' || c == '\'') &&
                i + 2 < n && s[i + 1] == c && s[i + 2] == c &&
                (c == '"' || spec.family == LangFamily.PYTHON)
            ) {
                val isPythonDocstring = spec.family == LangFamily.PYTHON && isOnlyHorizontalSpaceBeforeOnLine(s, i)
                i = scanStringWithSegments(
                    s = s,
                    start = i,
                    quoteChar = c,
                    isTriple = true,
                    isRaw = spec.family == LangFamily.PYTHON && isPythonDocstring,
                    supportsDollarInterp = spec.family == LangFamily.KOTLIN || spec.family == LangFamily.DART,
                    supportsBraceInterp = false,
                    supportsSwiftParenInterp = spec.family == LangFamily.SWIFT,
                    defaultType = if (isPythonDocstring) CodeTokenType.DOC_COMMENT else CodeTokenType.STRING,
                    emit = ::emit
                )
                lastToken = "\""
                continue
            }

            // 9. Backtick strings (`...`)
            if (c == '`' && spec.supportsBacktickString) {
                i = scanStringWithSegments(
                    s = s,
                    start = i,
                    quoteChar = '`',
                    isTriple = false,
                    isRaw = spec.family == LangFamily.GO,
                    supportsDollarInterp = spec.supportsBraceInterpInBackticks,
                    supportsBraceInterp = false,
                    supportsSwiftParenInterp = false,
                    defaultType = CodeTokenType.STRING,
                    emit = ::emit
                )
                lastToken = "`"
                continue
            }

            // 10. Rust lifetimes ('a, 'static, '_) vs char literals ('x', '\n')
            if (c == '\'' && spec.supportsLifetimes) {
                val nextChar = if (i + 1 < n) s[i + 1] else '\u0000'
                if (nextChar != '\\' && (nextChar.isLetter() || nextChar == '_')) {
                    var probe = i + 1
                    while (probe < n && (s[probe].isLetterOrDigit() || s[probe] == '_')) probe++
                    if (probe >= n || s[probe] != '\'') {
                        emit(i, probe, CodeTokenType.ANNOTATION)
                        i = probe
                        lastToken = "'"
                        continue
                    }
                }
            }

            // 11. Standard single & double-quoted strings / char literals
            if (c == '"' || c == '\'') {
                val isSingleRaw = c == '\'' && (spec.family == LangFamily.PHP || spec.family == LangFamily.RUBY)
                i = scanStringWithSegments(
                    s = s,
                    start = i,
                    quoteChar = c,
                    isTriple = false,
                    isRaw = isSingleRaw,
                    supportsDollarInterp = c == '"' && spec.supportsDollarInterpInDoubleQuotes,
                    supportsBraceInterp = false,
                    supportsSwiftParenInterp = c == '"' && spec.family == LangFamily.SWIFT,
                    defaultType = CodeTokenType.STRING,
                    emit = ::emit
                )
                lastToken = c.toString()
                continue
            }

            // 12. Annotations / Decorators (@Name) or Ruby @ivar / :symbol
            if (c == '@') {
                if (spec.family == LangFamily.RUBY) {
                    var end = i + 1
                    if (end < n && s[end] == '@') end++
                    while (end < n && (s[end].isLetterOrDigit() || s[end] == '_')) end++
                    if (end > i + 1) {
                        emit(i, end, CodeTokenType.SELF_VAR)
                        i = end
                        lastToken = "@var"
                        continue
                    }
                } else if (spec.supportsAtAnnotations && i + 1 < n && (s[i + 1].isLetter() || s[i + 1] == '_')) {
                    var end = i + 1
                    while (end < n && (s[end].isLetterOrDigit() || s[end] == '_')) end++
                    emit(i, end, CodeTokenType.ANNOTATION)
                    i = end
                    lastToken = "@"
                    continue
                }
            }

            // 13. C# [Attribute] on attribute-like lines
            if (spec.family == LangFamily.CSHARP && c == '[' && isOnlyHorizontalSpaceBeforeOnLine(s, i)) {
                val end = findBalancedBracketEnd(s, i, '[', ']')
                if (end > i + 1 && s.substring(i, end).none { it == '\n' }) {
                    emit(i, end, CodeTokenType.ANNOTATION)
                    i = end
                    lastToken = "]"
                    continue
                }
            }

            // 14. Ruby symbols (:symbol)
            if (spec.family == LangFamily.RUBY && c == ':' && i + 1 < n && (s[i + 1].isLetter() || s[i + 1] == '_') &&
                (i == 0 || !s[i - 1].isLetterOrDigit())
            ) {
                var end = i + 1
                while (end < n && (s[end].isLetterOrDigit() || s[end] == '_')) end++
                emit(i, end, CodeTokenType.ATTRIBUTE)
                i = end
                lastToken = ":sym"
                continue
            }

            // 15. PHP $variables
            if (spec.family == LangFamily.PHP && c == '$' && i + 1 < n && (s[i + 1].isLetter() || s[i + 1] == '_')) {
                var end = i + 1
                while (end < n && (s[end].isLetterOrDigit() || s[end] == '_')) end++
                emit(i, end, CodeTokenType.SELF_VAR)
                i = end
                lastToken = "\$var"
                continue
            }

            // 16. Numbers (hex, binary, octal, floats, suffixes)
            if (c.isDigit() || (c == '.' && i + 1 < n && s[i + 1].isDigit() && (i == 0 || !s[i - 1].isLetterOrDigit()))) {
                val numEnd = scanNumber(s, i)
                emit(i, numEnd, CodeTokenType.NUMBER)
                i = numEnd
                lastToken = "0"
                continue
            }

            // 17. Identifiers, Keywords, Types, Functions, Constants
            if (c.isLetter() || c == '_') {
                var end = i + 1
                while (end < n && (s[end].isLetterOrDigit() || s[end] == '_')) end++
                val word = s.substring(i, end)

                // Check Rust macro invocation (ident!)
                if (spec.supportsRustMacros && end < n && s[end] == '!' && !(end + 1 < n && s[end + 1] == '=')) {
                    emit(i, end + 1, CodeTokenType.FUNCTION)
                    i = end + 1
                    lastToken = word
                    continue
                }

                val nextNonWs = peekNextNonWhitespace(s, end)
                val tokenType: CodeTokenType? = when {
                    word in spec.booleanLiterals -> CodeTokenType.BOOLEAN
                    word in spec.selfVars -> CodeTokenType.SELF_VAR
                    word in spec.controlFlowKeywords -> CodeTokenType.CONTROL_FLOW
                    word in spec.declarationKeywords -> CodeTokenType.KEYWORD
                    word in spec.builtinTypes -> CodeTokenType.TYPE
                    word in spec.builtinFunctions -> CodeTokenType.FUNCTION
                    word.startsWith("__") && word.endsWith("__") && word.length > 4 -> CodeTokenType.ANNOTATION
                    nextNonWs == '(' -> CodeTokenType.FUNCTION
                    isAllCapsConstant(word) -> CodeTokenType.NUMBER
                    word[0].isUpperCase() && word.any { it.isLowerCase() } -> CodeTokenType.TYPE
                    (lastToken == "." || lastToken == "::" || lastToken == "->") && nextNonWs != '(' -> CodeTokenType.ATTRIBUTE
                    else -> null
                }

                if (tokenType != null) {
                    emit(i, end, tokenType)
                }
                i = end
                lastToken = word
                continue
            }

            // 18. Operators
            val opEnd = scanOperator(s, i)
            if (opEnd > i) {
                val op = s.substring(i, opEnd)
                emit(i, opEnd, CodeTokenType.OPERATOR)
                i = opEnd
                lastToken = op
                continue
            }

            // 19. Other punctuation (brackets, commas, dots, semicolons)
            lastToken = c.toString()
            i++
        }

        return spans
    }

    // ==================== HTML / XML SCANNER ====================

    private fun tokenizeHtml(s: String): List<CodeTokenSpan> {
        val n = s.length
        val spans = ArrayList<CodeTokenSpan>(n / 6 + 8)
        var i = 0

        while (i < n) {
            // HTML comment <!-- ... -->
            if (s.startsWith("<!--", i)) {
                val close = s.indexOf("-->", i + 4)
                val end = if (close == -1) n else close + 3
                spans.add(CodeTokenSpan(i, end, CodeTokenType.COMMENT))
                i = end
                continue
            }

            // <!DOCTYPE ...> or <?xml ...?>
            if (s.startsWith("<!", i) || s.startsWith("<?", i)) {
                val close = s.indexOf('>', i + 2)
                val end = if (close == -1) n else close + 1
                spans.add(CodeTokenSpan(i, end, CodeTokenType.ANNOTATION))
                i = end
                continue
            }

            // Opening or closing tag <tag ...> or </tag>
            if (s[i] == '<') {
                val isClosing = i + 1 < n && s[i + 1] == '/'
                val bracketEnd = if (isClosing) i + 2 else i + 1
                spans.add(CodeTokenSpan(i, bracketEnd, CodeTokenType.OPERATOR))
                i = bracketEnd

                // Tag name
                while (i < n && s[i].isWhitespace()) i++
                val tagStart = i
                while (i < n && (s[i].isLetterOrDigit() || s[i] in setOf('-', '_', ':'))) i++
                if (i > tagStart) {
                    spans.add(CodeTokenSpan(tagStart, i, CodeTokenType.TYPE))
                }

                // Attributes inside tag until '>'
                while (i < n) {
                    val ch = s[i]
                    if (ch == '>') {
                        spans.add(CodeTokenSpan(i, i + 1, CodeTokenType.OPERATOR))
                        i++
                        break
                    }
                    if (ch == '/' && i + 1 < n && s[i + 1] == '>') {
                        spans.add(CodeTokenSpan(i, i + 2, CodeTokenType.OPERATOR))
                        i += 2
                        break
                    }
                    if (ch.isWhitespace()) {
                        i++
                        continue
                    }
                    if (ch == '=') {
                        spans.add(CodeTokenSpan(i, i + 1, CodeTokenType.OPERATOR))
                        i++
                        continue
                    }
                    if (ch == '"' || ch == '\'') {
                        val strEnd = scanSimpleQuotedString(s, i, ch)
                        spans.add(CodeTokenSpan(i, strEnd, CodeTokenType.STRING))
                        i = strEnd
                        continue
                    }
                    if (ch.isLetter() || ch == '_' || ch == ':' || ch == '@') {
                        val attrStart = i
                        i++
                        while (i < n && (s[i].isLetterOrDigit() || s[i] in setOf('-', '_', ':', '.'))) i++
                        spans.add(CodeTokenSpan(attrStart, i, CodeTokenType.ATTRIBUTE))
                        continue
                    }
                    i++
                }
                continue
            }

            // HTML Entities &amp; &#123;
            if (s[i] == '&') {
                val semi = s.indexOf(';', i + 1)
                if (semi != -1 && semi - i <= 10 && s.substring(i + 1, semi).all { it.isLetterOrDigit() || it == '#' }) {
                    spans.add(CodeTokenSpan(i, semi + 1, CodeTokenType.NUMBER))
                    i = semi + 1
                    continue
                }
            }

            i++
        }

        return spans
    }

    // ==================== CSS / SCSS SCANNER ====================

    private val cssKeywords = setOf(
        "none", "auto", "inherit", "initial", "unset", "block", "inline",
        "inline-block", "flex", "inline-flex", "grid", "absolute", "relative",
        "fixed", "sticky", "static", "center", "left", "right", "top", "bottom",
        "solid", "dashed", "dotted", "pointer", "hidden", "visible", "scroll",
        "transparent", "currentColor", "bold", "normal", "italic", "uppercase",
        "lowercase", "nowrap", "wrap", "row", "column", "space-between",
        "space-around", "stretch", "cover", "contain", "ease", "ease-in-out",
        "linear", "infinite", "body", "html", "div", "span", "section", "header",
        "footer", "main", "nav", "button", "input", "a", "p", "h1", "h2", "h3", "ul", "li"
    )

    private fun tokenizeCss(s: String): List<CodeTokenSpan> {
        val n = s.length
        val spans = ArrayList<CodeTokenSpan>(n / 6 + 8)
        var i = 0
        var braceDepth = 0

        while (i < n) {
            val c = s[i]
            if (c.isWhitespace()) {
                i++
                continue
            }
            if (c == '/' && i + 1 < n && s[i + 1] == '*') {
                val close = s.indexOf("*/", i + 2)
                val end = if (close == -1) n else close + 2
                spans.add(CodeTokenSpan(i, end, CodeTokenType.COMMENT))
                i = end
                continue
            }
            if (c == '/' && i + 1 < n && s[i + 1] == '/') {
                var end = i + 2
                while (end < n && s[end] != '\n') end++
                spans.add(CodeTokenSpan(i, end, CodeTokenType.COMMENT))
                i = end
                continue
            }
            if (c == '"' || c == '\'') {
                val end = scanSimpleQuotedString(s, i, c)
                spans.add(CodeTokenSpan(i, end, CodeTokenType.STRING))
                i = end
                continue
            }
            if (c == '{') {
                braceDepth++
                i++
                continue
            }
            if (c == '}') {
                braceDepth = (braceDepth - 1).coerceAtLeast(0)
                i++
                continue
            }

            // At-rule (@media, @keyframes, @import)
            if (c == '@' && i + 1 < n && (s[i + 1].isLetter() || s[i + 1] == '-')) {
                var end = i + 1
                while (end < n && (s[end].isLetterOrDigit() || s[end] == '-' || s[end] == '_')) end++
                spans.add(CodeTokenSpan(i, end, CodeTokenType.ANNOTATION))
                i = end
                continue
            }

            // !important
            if (c == '!' && s.startsWith("!important", i, ignoreCase = true)) {
                spans.add(CodeTokenSpan(i, i + 10, CodeTokenType.BOOLEAN))
                i += 10
                continue
            }

            // Hex colors (#fff, #0F172A) vs #id selectors
            if (c == '#' && i + 1 < n && (s[i + 1].isLetterOrDigit() || s[i + 1] == '-' || s[i + 1] == '_')) {
                var end = i + 1
                while (end < n && (s[end].isLetterOrDigit() || s[end] == '-' || s[end] == '_')) end++
                val body = s.substring(i + 1, end)
                val isHexColor = braceDepth > 0 && body.length in listOf(3, 4, 6, 8) && body.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
                spans.add(CodeTokenSpan(i, end, if (isHexColor) CodeTokenType.NUMBER else CodeTokenType.SELF_VAR))
                i = end
                continue
            }

            // Class selector .card-title
            if (c == '.' && braceDepth == 0 && i + 1 < n && (s[i + 1].isLetter() || s[i + 1] == '-' || s[i + 1] == '_')) {
                var end = i + 1
                while (end < n && (s[end].isLetterOrDigit() || s[end] == '-' || s[end] == '_')) end++
                spans.add(CodeTokenSpan(i, end, CodeTokenType.TYPE))
                i = end
                continue
            }

            // Pseudo-class / pseudo-element (:hover, ::before)
            if (c == ':' && braceDepth == 0 && i + 1 < n && (s[i + 1] == ':' || s[i + 1].isLetter())) {
                var end = i + 1
                if (end < n && s[end] == ':') end++
                while (end < n && (s[end].isLetterOrDigit() || s[end] == '-')) end++
                spans.add(CodeTokenSpan(i, end, CodeTokenType.CONTROL_FLOW))
                i = end
                continue
            }

            // Numbers + CSS units (16px, 1.5rem, 100%, 200ms)
            if (c.isDigit() || (c == '.' && i + 1 < n && s[i + 1].isDigit())) {
                var end = scanNumber(s, i)
                while (end < n && (s[end].isLetter() || s[end] == '%')) end++
                spans.add(CodeTokenSpan(i, end, CodeTokenType.NUMBER))
                i = end
                continue
            }

            // Properties (inside { ... } before ':') or functions (rgb(...)) or CSS keywords
            if (c.isLetter() || c == '-' || c == '_') {
                var end = i + 1
                while (end < n && (s[end].isLetterOrDigit() || s[end] == '-' || s[end] == '_')) end++
                val word = s.substring(i, end)
                val nextNonWs = peekNextNonWhitespace(s, end)
                val type = when {
                    braceDepth > 0 && nextNonWs == ':' -> CodeTokenType.ATTRIBUTE
                    nextNonWs == '(' -> CodeTokenType.FUNCTION
                    word.lowercase() in cssKeywords -> CodeTokenType.KEYWORD
                    else -> null
                }
                if (type != null) {
                    spans.add(CodeTokenSpan(i, end, type))
                }
                i = end
                continue
            }

            if (c in setOf(':', '>', '+', '~', '*')) {
                spans.add(CodeTokenSpan(i, i + 1, CodeTokenType.OPERATOR))
            }
            i++
        }
        return spans
    }

    // ==================== SQL SCANNER ====================

    private val sqlKeywords = setOf(
        "SELECT", "DISTINCT", "AS", "FROM", "INSERT", "UPDATE", "DELETE",
        "CREATE", "ALTER", "DROP", "TRUNCATE", "TABLE", "VIEW", "INDEX",
        "DATABASE", "SCHEMA", "TRIGGER", "PROCEDURE", "FUNCTION", "CONSTRAINT",
        "PRIMARY", "KEY", "FOREIGN", "REFERENCES", "UNIQUE", "CHECK", "DEFAULT",
        "AUTO_INCREMENT", "AUTOINCREMENT", "CASCADE", "EXPLAIN", "WITH", "IF",
        "EXISTS", "REPLACE", "PRAGMA"
    )

    private val sqlControlFlow = setOf(
        "WHERE", "AND", "OR", "NOT", "IN", "IS", "LIKE", "ILIKE", "BETWEEN",
        "JOIN", "INNER", "LEFT", "RIGHT", "FULL", "OUTER", "CROSS", "ON",
        "USING", "GROUP", "BY", "HAVING", "ORDER", "ASC", "DESC", "LIMIT",
        "OFFSET", "UNION", "ALL", "CASE", "WHEN", "THEN", "ELSE", "END",
        "INTO", "VALUES", "SET"
    )

    private val sqlTypes = setOf(
        "INT", "INTEGER", "BIGINT", "SMALLINT", "TINYINT", "DECIMAL", "NUMERIC",
        "FLOAT", "REAL", "DOUBLE", "VARCHAR", "NVARCHAR", "CHAR", "TEXT",
        "BOOLEAN", "BOOL", "DATE", "TIME", "TIMESTAMP", "DATETIME", "BLOB",
        "JSON", "JSONB", "UUID", "SERIAL"
    )

    private val sqlFunctions = setOf(
        "COUNT", "SUM", "AVG", "MIN", "MAX", "COALESCE", "IFNULL", "NULLIF",
        "CAST", "CONVERT", "LOWER", "UPPER", "TRIM", "LENGTH", "SUBSTRING",
        "CONCAT", "NOW", "CURRENT_TIMESTAMP", "CURRENT_DATE", "ROW_NUMBER",
        "RANK", "DENSE_RANK", "STRFTIME", "ROUND"
    )

    private val sqlConstants = setOf("TRUE", "FALSE", "NULL")

    private fun tokenizeSql(s: String): List<CodeTokenSpan> {
        val n = s.length
        val spans = ArrayList<CodeTokenSpan>(n / 6 + 8)
        var i = 0

        while (i < n) {
            val c = s[i]
            if (c.isWhitespace()) {
                i++
                continue
            }
            if (c == '-' && i + 1 < n && s[i + 1] == '-') {
                var end = i + 2
                while (end < n && s[end] != '\n') end++
                spans.add(CodeTokenSpan(i, end, CodeTokenType.COMMENT))
                i = end
                continue
            }
            if (c == '/' && i + 1 < n && s[i + 1] == '*') {
                val close = s.indexOf("*/", i + 2)
                val end = if (close == -1) n else close + 2
                spans.add(CodeTokenSpan(i, end, CodeTokenType.COMMENT))
                i = end
                continue
            }
            if (c == '\'') {
                var end = i + 1
                while (end < n) {
                    if (s[end] == '\'') {
                        if (end + 1 < n && s[end + 1] == '\'') {
                            end += 2
                            continue
                        }
                        end++
                        break
                    }
                    end++
                }
                spans.add(CodeTokenSpan(i, end, CodeTokenType.STRING))
                i = end
                continue
            }
            if (c == '`' || c == '"') {
                val end = scanSimpleQuotedString(s, i, c)
                spans.add(CodeTokenSpan(i, end, CodeTokenType.ATTRIBUTE))
                i = end
                continue
            }
            if (c.isDigit()) {
                val end = scanNumber(s, i)
                spans.add(CodeTokenSpan(i, end, CodeTokenType.NUMBER))
                i = end
                continue
            }
            if (c.isLetter() || c == '_') {
                var end = i + 1
                while (end < n && (s[end].isLetterOrDigit() || s[end] == '_')) end++
                val upper = s.substring(i, end).uppercase()
                val nextNonWs = peekNextNonWhitespace(s, end)
                val type = when {
                    upper in sqlConstants -> CodeTokenType.BOOLEAN
                    upper in sqlControlFlow -> CodeTokenType.CONTROL_FLOW
                    upper in sqlKeywords -> CodeTokenType.KEYWORD
                    upper in sqlTypes -> CodeTokenType.TYPE
                    upper in sqlFunctions || nextNonWs == '(' -> CodeTokenType.FUNCTION
                    else -> null
                }
                if (type != null) {
                    spans.add(CodeTokenSpan(i, end, type))
                }
                i = end
                continue
            }
            val opEnd = scanOperator(s, i)
            if (opEnd > i) {
                spans.add(CodeTokenSpan(i, opEnd, CodeTokenType.OPERATOR))
                i = opEnd
                continue
            }
            i++
        }
        return spans
    }

    // ==================== JSON / JSONC SCANNER ====================

    private fun tokenizeJson(s: String): List<CodeTokenSpan> {
        val n = s.length
        val spans = ArrayList<CodeTokenSpan>(n / 6 + 8)
        var i = 0

        while (i < n) {
            val c = s[i]
            if (c.isWhitespace()) {
                i++
                continue
            }
            if (c == '/' && i + 1 < n && s[i + 1] == '/') {
                var end = i + 2
                while (end < n && s[end] != '\n') end++
                spans.add(CodeTokenSpan(i, end, CodeTokenType.COMMENT))
                i = end
                continue
            }
            if (c == '/' && i + 1 < n && s[i + 1] == '*') {
                val close = s.indexOf("*/", i + 2)
                val end = if (close == -1) n else close + 2
                spans.add(CodeTokenSpan(i, end, CodeTokenType.COMMENT))
                i = end
                continue
            }
            if (c == '"' || c == '\'') {
                // Determine if this string is an object property key ("key":)
                val probeEnd = scanSimpleQuotedString(s, i, c)
                val isKey = peekNextNonWhitespace(s, probeEnd) == ':'
                i = scanStringWithSegments(
                    s = s,
                    start = i,
                    quoteChar = c,
                    isTriple = false,
                    isRaw = false,
                    supportsDollarInterp = false,
                    supportsBraceInterp = false,
                    supportsSwiftParenInterp = false,
                    defaultType = if (isKey) CodeTokenType.ATTRIBUTE else CodeTokenType.STRING,
                    emit = { st, en, tp -> spans.add(CodeTokenSpan(st, en, tp)) }
                )
                continue
            }
            if (c == '-' && i + 1 < n && s[i + 1].isDigit()) {
                val end = scanNumber(s, i + 1)
                spans.add(CodeTokenSpan(i, end, CodeTokenType.NUMBER))
                i = end
                continue
            }
            if (c.isDigit()) {
                val end = scanNumber(s, i)
                spans.add(CodeTokenSpan(i, end, CodeTokenType.NUMBER))
                i = end
                continue
            }
            if (c.isLetter() || c == '_') {
                var end = i + 1
                while (end < n && (s[end].isLetterOrDigit() || s[end] == '_')) end++
                val word = s.substring(i, end)
                when {
                    word == "true" || word == "false" || word == "null" -> {
                        spans.add(CodeTokenSpan(i, end, CodeTokenType.BOOLEAN))
                    }
                    peekNextNonWhitespace(s, end) == ':' -> {
                        spans.add(CodeTokenSpan(i, end, CodeTokenType.ATTRIBUTE))
                    }
                }
                i = end
                continue
            }
            if (c == ':') {
                spans.add(CodeTokenSpan(i, i + 1, CodeTokenType.OPERATOR))
            }
            i++
        }
        return spans
    }

    // ==================== BASH / SHELL SCANNER ====================

    private val bashKeywords = setOf(
        "function", "export", "local", "readonly", "declare", "typeset",
        "unset", "source", "alias", "unalias", "set"
    )
    private val bashControlFlow = setOf(
        "if", "then", "elif", "else", "fi", "case", "esac", "for", "while",
        "until", "do", "done", "in", "select", "return", "exit", "break", "continue"
    )
    private val bashCommands = setOf(
        "echo", "printf", "cd", "pwd", "ls", "mkdir", "rmdir", "rm", "cp", "mv",
        "cat", "head", "tail", "grep", "egrep", "sed", "awk", "find", "xargs",
        "chmod", "chown", "curl", "wget", "tar", "zip", "unzip", "git", "docker",
        "kubectl", "npm", "npx", "node", "python", "python3", "pip", "gradle",
        "adb", "sudo", "apt", "brew", "systemctl", "read", "shift", "trap",
        "eval", "exec", "test", "sleep", "touch", "sort", "uniq", "wc"
    )

    private fun tokenizeBash(s: String): List<CodeTokenSpan> {
        val n = s.length
        val spans = ArrayList<CodeTokenSpan>(n / 6 + 8)
        var i = 0

        while (i < n) {
            val c = s[i]
            if (c.isWhitespace()) {
                i++
                continue
            }
            if (c == '#') {
                var end = i + 1
                while (end < n && s[end] != '\n') end++
                val isShebang = i == 0 && s.startsWith("#!")
                spans.add(CodeTokenSpan(i, end, if (isShebang) CodeTokenType.ANNOTATION else CodeTokenType.COMMENT))
                i = end
                continue
            }
            if (c == '"' || c == '\'') {
                i = scanStringWithSegments(
                    s = s,
                    start = i,
                    quoteChar = c,
                    isTriple = false,
                    isRaw = c == '\'',
                    supportsDollarInterp = c == '"',
                    supportsBraceInterp = false,
                    supportsSwiftParenInterp = false,
                    defaultType = CodeTokenType.STRING,
                    emit = { st, en, tp -> spans.add(CodeTokenSpan(st, en, tp)) }
                )
                continue
            }
            // $VAR, ${VAR}, $1, $@, $?
            if (c == '$') {
                if (i + 1 < n && s[i + 1] == '{') {
                    val close = s.indexOf('}', i + 2)
                    val end = if (close == -1) n else close + 1
                    spans.add(CodeTokenSpan(i, end, CodeTokenType.SELF_VAR))
                    i = end
                    continue
                }
                if (i + 1 < n && (s[i + 1].isLetterOrDigit() || s[i + 1] in setOf('_', '@', '*', '?', '#', '$', '!'))) {
                    var end = i + 2
                    if (s[i + 1].isLetter() || s[i + 1] == '_') {
                        while (end < n && (s[end].isLetterOrDigit() || s[end] == '_')) end++
                    }
                    spans.add(CodeTokenSpan(i, end, CodeTokenType.SELF_VAR))
                    i = end
                    continue
                }
            }
            // CLI flags (--help, -rf)
            if (c == '-' && (i == 0 || s[i - 1].isWhitespace()) && i + 1 < n && (s[i + 1].isLetter() || s[i + 1] == '-')) {
                var end = i + 1
                while (end < n && (s[end].isLetterOrDigit() || s[end] == '-' || s[end] == '_')) end++
                spans.add(CodeTokenSpan(i, end, CodeTokenType.ATTRIBUTE))
                i = end
                continue
            }
            if (c.isDigit() && (i == 0 || s[i - 1].isWhitespace() || s[i - 1] == '=')) {
                val end = scanNumber(s, i)
                spans.add(CodeTokenSpan(i, end, CodeTokenType.NUMBER))
                i = end
                continue
            }
            if (c.isLetter() || c == '_') {
                var end = i + 1
                while (end < n && (s[end].isLetterOrDigit() || s[end] == '_' || s[end] == '-')) end++
                val word = s.substring(i, end)
                val type = when {
                    word == "true" || word == "false" -> CodeTokenType.BOOLEAN
                    word in bashControlFlow -> CodeTokenType.CONTROL_FLOW
                    word in bashKeywords -> CodeTokenType.KEYWORD
                    word in bashCommands -> CodeTokenType.FUNCTION
                    peekNextNonWhitespace(s, end) == '(' -> CodeTokenType.FUNCTION
                    else -> null
                }
                if (type != null) {
                    spans.add(CodeTokenSpan(i, end, type))
                }
                i = end
                continue
            }
            if (c in setOf('|', '&', '>', '<', ';', '=')) {
                val end = if (i + 1 < n && s[i + 1] == c) i + 2 else i + 1
                spans.add(CodeTokenSpan(i, end, CodeTokenType.OPERATOR))
                i = end
                continue
            }
            i++
        }
        return spans
    }

    // ==================== YAML / TOML SCANNER ====================

    private fun tokenizeConfig(s: String, isToml: Boolean): List<CodeTokenSpan> {
        val n = s.length
        val spans = ArrayList<CodeTokenSpan>(n / 6 + 8)
        var i = 0

        while (i < n) {
            val c = s[i]
            if (c.isWhitespace()) {
                i++
                continue
            }
            if (c == '#') {
                var end = i + 1
                while (end < n && s[end] != '\n') end++
                spans.add(CodeTokenSpan(i, end, CodeTokenType.COMMENT))
                i = end
                continue
            }
            if (isToml && c == '[' && isOnlyHorizontalSpaceBeforeOnLine(s, i)) {
                val close = s.indexOf('\n', i)
                val lineEnd = if (close == -1) n else close
                val lastBracket = s.lastIndexOf(']', lineEnd)
                if (lastBracket > i) {
                    spans.add(CodeTokenSpan(i, lastBracket + 1, CodeTokenType.ANNOTATION))
                    i = lastBracket + 1
                    continue
                }
            }
            if (!isToml && isAtLineStart(s, i) && (s.startsWith("---", i) || s.startsWith("...", i))) {
                spans.add(CodeTokenSpan(i, i + 3, CodeTokenType.OPERATOR))
                i += 3
                continue
            }
            if (c == '"' || c == '\'') {
                val end = scanSimpleQuotedString(s, i, c)
                spans.add(CodeTokenSpan(i, end, CodeTokenType.STRING))
                i = end
                continue
            }
            if (c.isDigit()) {
                val end = scanNumber(s, i)
                spans.add(CodeTokenSpan(i, end, CodeTokenType.NUMBER))
                i = end
                continue
            }
            if (c.isLetter() || c == '_') {
                var end = i + 1
                while (end < n && (s[end].isLetterOrDigit() || s[end] == '_' || s[end] == '-' || s[end] == '.')) end++
                val word = s.substring(i, end)
                val nextNonWs = peekNextNonWhitespace(s, end)
                val type = when {
                    (!isToml && nextNonWs == ':') || (isToml && nextNonWs == '=') -> CodeTokenType.ATTRIBUTE
                    word.lowercase() in setOf("true", "false", "null", "yes", "no", "on", "off") -> CodeTokenType.BOOLEAN
                    else -> null
                }
                if (type != null) {
                    spans.add(CodeTokenSpan(i, end, type))
                }
                i = end
                continue
            }
            if (c == ':' || c == '=' || (c == '-' && (i + 1 < n && s[i + 1] == ' '))) {
                spans.add(CodeTokenSpan(i, i + 1, CodeTokenType.OPERATOR))
            }
            i++
        }
        return spans
    }

    // ==================== MARKDOWN SCANNER ====================

    private fun tokenizeMarkdown(s: String): List<CodeTokenSpan> {
        val n = s.length
        val spans = ArrayList<CodeTokenSpan>(n / 6 + 8)
        var i = 0

        while (i < n) {
            val c = s[i]
            if (c == '#' && isOnlyHorizontalSpaceBeforeOnLine(s, i)) {
                var end = i
                while (end < n && s[end] != '\n') end++
                spans.add(CodeTokenSpan(i, end, CodeTokenType.KEYWORD))
                i = end
                continue
            }
            if (c == '>' && isOnlyHorizontalSpaceBeforeOnLine(s, i)) {
                var end = i
                while (end < n && s[end] != '\n') end++
                spans.add(CodeTokenSpan(i, end, CodeTokenType.DOC_COMMENT))
                i = end
                continue
            }
            if (c == '`') {
                val close = s.indexOf('`', i + 1)
                if (close != -1 && s.indexOf('\n', i + 1).let { it == -1 || it > close }) {
                    spans.add(CodeTokenSpan(i, close + 1, CodeTokenType.STRING))
                    i = close + 1
                    continue
                }
            }
            if (c == '*' && i + 1 < n && s[i + 1] == '*') {
                val close = s.indexOf("**", i + 2)
                if (close != -1 && s.indexOf('\n', i + 2).let { it == -1 || it > close }) {
                    spans.add(CodeTokenSpan(i, close + 2, CodeTokenType.CONTROL_FLOW))
                    i = close + 2
                    continue
                }
            }
            if (c == '[') {
                val closeBracket = s.indexOf(']', i + 1)
                if (closeBracket != -1 && closeBracket + 1 < n && s[closeBracket + 1] == '(') {
                    val closeParen = s.indexOf(')', closeBracket + 2)
                    if (closeParen != -1 && s.indexOf('\n', i + 1).let { it == -1 || it > closeParen }) {
                        spans.add(CodeTokenSpan(i, closeBracket + 1, CodeTokenType.TYPE))
                        spans.add(CodeTokenSpan(closeBracket + 1, closeParen + 1, CodeTokenType.STRING))
                        i = closeParen + 1
                        continue
                    }
                }
            }
            i++
        }
        return spans
    }

    // ==================== SCANNER PRIMITIVES ====================

    private fun scanStringWithSegments(
        s: String,
        start: Int,
        quoteChar: Char,
        isTriple: Boolean,
        isRaw: Boolean,
        supportsDollarInterp: Boolean,
        supportsBraceInterp: Boolean,
        supportsSwiftParenInterp: Boolean,
        defaultType: CodeTokenType,
        emit: (Int, Int, CodeTokenType) -> Unit
    ): Int {
        val n = s.length
        val openLen = if (isTriple) 3 else 1
        var i = start + openLen
        var segStart = start

        while (i < n) {
            val ch = s[i]

            if (isTriple) {
                if (ch == quoteChar && i + 2 < n && s[i + 1] == quoteChar && s[i + 2] == quoteChar) {
                    emit(segStart, i + 3, defaultType)
                    return i + 3
                }
            } else {
                if (ch == quoteChar) {
                    if (isRaw && i + 1 < n && s[i + 1] == quoteChar && defaultType == CodeTokenType.STRING) {
                        // C# verbatim "" escape
                        emit(segStart, i, defaultType)
                        emit(i, i + 2, CodeTokenType.STRING_ESCAPE)
                        i += 2
                        segStart = i
                        continue
                    }
                    emit(segStart, i + 1, defaultType)
                    return i + 1
                }
                if (ch == '\n') {
                    emit(segStart, i, defaultType)
                    return i
                }
            }

            if (!isRaw && ch == '\\' && i + 1 < n) {
                if (supportsSwiftParenInterp && s[i + 1] == '(') {
                    val close = findBalancedBracketEnd(s, i + 1, '(', ')')
                    emit(segStart, i, defaultType)
                    emit(i, close, CodeTokenType.STRING_ESCAPE)
                    i = close
                    segStart = i
                    continue
                }
                val escEnd = when {
                    s[i + 1] == 'u' && i + 5 < n -> i + 6
                    s[i + 1] == 'x' && i + 3 < n -> i + 4
                    else -> i + 2
                }
                emit(segStart, i, defaultType)
                emit(i, escEnd, CodeTokenType.STRING_ESCAPE)
                i = escEnd
                segStart = i
                continue
            }

            if (supportsDollarInterp && ch == '$' && i + 1 < n) {
                val next = s[i + 1]
                if (next == '{') {
                    val close = findBalancedBracketEnd(s, i + 1, '{', '}')
                    emit(segStart, i, defaultType)
                    emit(i, close, CodeTokenType.STRING_ESCAPE)
                    i = close
                    segStart = i
                    continue
                } else if (next.isLetter() || next == '_') {
                    var end = i + 2
                    while (end < n && (s[end].isLetterOrDigit() || s[end] == '_')) end++
                    emit(segStart, i, defaultType)
                    emit(i, end, CodeTokenType.STRING_ESCAPE)
                    i = end
                    segStart = i
                    continue
                }
            }

            if (supportsBraceInterp && ch == '{') {
                if (i + 1 < n && s[i + 1] == '{') {
                    emit(segStart, i, defaultType)
                    emit(i, i + 2, CodeTokenType.STRING_ESCAPE)
                    i += 2
                    segStart = i
                    continue
                }
                val close = findBalancedBracketEnd(s, i, '{', '}')
                emit(segStart, i, defaultType)
                emit(i, close, CodeTokenType.STRING_ESCAPE)
                i = close
                segStart = i
                continue
            }

            i++
        }

        emit(segStart, n, defaultType)
        return n
    }

    private fun scanSimpleQuotedString(s: String, start: Int, quote: Char): Int {
        val n = s.length
        var i = start + 1
        while (i < n) {
            val c = s[i]
            if (c == '\\' && i + 1 < n) {
                i += 2
                continue
            }
            if (c == quote) return i + 1
            if (c == '\n') return i
            i++
        }
        return n
    }

    private fun tryScanRustRawString(s: String, start: Int): Int {
        val n = s.length
        var p = start
        if (s[p] == 'b') p++
        if (p >= n || s[p] != 'r') return -1
        p++
        var hashes = 0
        while (p < n && s[p] == '#') {
            hashes++
            p++
        }
        if (p >= n || s[p] != '"') return -1
        p++
        while (p < n) {
            if (s[p] == '"') {
                var match = true
                for (h in 1..hashes) {
                    if (p + h >= n || s[p + h] != '#') {
                        match = false
                        break
                    }
                }
                if (match) return p + hashes + 1
            }
            p++
        }
        return n
    }

    private fun isPythonStringPrefix(s: String, i: Int): Boolean {
        val n = s.length
        val c0 = s[i].lowercaseChar()
        if (c0 !in setOf('f', 'r', 'b', 'u')) return false
        if (i + 1 < n && (s[i + 1] == '"' || s[i + 1] == '\'')) return true
        if (i + 2 < n && (s[i + 2] == '"' || s[i + 2] == '\'')) {
            val c1 = s[i + 1].lowercaseChar()
            return (c0 == 'f' && c1 == 'r') || (c0 == 'r' && c1 == 'f') ||
                (c0 == 'b' && c1 == 'r') || (c0 == 'r' && c1 == 'b')
        }
        return false
    }

    private fun scanJsRegexLiteral(s: String, start: Int): Int {
        val n = s.length
        var i = start + 1
        if (i >= n || s[i] == '\n') return -1
        var inCharClass = false
        while (i < n) {
            val c = s[i]
            if (c == '\n') return -1
            if (c == '\\' && i + 1 < n) {
                i += 2
                continue
            }
            if (c == '[') inCharClass = true
            else if (c == ']') inCharClass = false
            else if (c == '/' && !inCharClass) {
                var end = i + 1
                while (end < n && s[end] in setOf('g', 'i', 'm', 's', 'u', 'v', 'y', 'd')) end++
                return end
            }
            i++
        }
        return -1
    }

    private fun isRegexAllowedAfter(lastToken: String): Boolean {
        if (lastToken.isEmpty()) return true
        return lastToken in setOf(
            "=", "(", "[", "{", ",", ":", ";", "!", "?", "&", "|", "&&", "||",
            "=>", "+", "-", "*", "%", "<", ">", "==", "===", "!=", "!==",
            "return", "case", "throw", "typeof", "await", "yield", "delete", "in", "of"
        )
    }

    private fun scanNumber(s: String, start: Int): Int {
        val n = s.length
        var i = start
        if (s[i] == '0' && i + 1 < n) {
            when (s[i + 1].lowercaseChar()) {
                'x' -> {
                    i += 2
                    while (i < n && (s[i] in '0'..'9' || s[i] in 'a'..'f' || s[i] in 'A'..'F' || s[i] == '_')) i++
                    while (i < n && s[i] in setOf('u', 'U', 'l', 'L')) i++
                    return i
                }
                'b' -> {
                    i += 2
                    while (i < n && (s[i] == '0' || s[i] == '1' || s[i] == '_')) i++
                    while (i < n && s[i] in setOf('u', 'U', 'l', 'L')) i++
                    return i
                }
                'o' -> {
                    i += 2
                    while (i < n && (s[i] in '0'..'7' || s[i] == '_')) i++
                    while (i < n && s[i] in setOf('u', 'U', 'l', 'L')) i++
                    return i
                }
            }
        }
        while (i < n && (s[i].isDigit() || s[i] == '_')) i++
        if (i + 1 < n && s[i] == '.' && s[i + 1].isDigit()) {
            i += 2
            while (i < n && (s[i].isDigit() || s[i] == '_')) i++
        }
        if (i < n && (s[i] == 'e' || s[i] == 'E')) {
            var exp = i + 1
            if (exp < n && (s[exp] == '+' || s[exp] == '-')) exp++
            if (exp < n && s[exp].isDigit()) {
                i = exp + 1
                while (i < n && (s[i].isDigit() || s[i] == '_')) i++
            }
        }
        while (i < n && s[i] in setOf('f', 'F', 'd', 'D', 'u', 'U', 'l', 'L')) i++
        return i
    }

    private fun scanOperator(s: String, i: Int): Int {
        val n = s.length
        if (i + 2 < n) {
            val tri = s.substring(i, i + 3)
            if (tri in setOf("===", "!==", "..<", "...", "<<=", ">>=")) return i + 3
        }
        if (i + 1 < n) {
            val di = s.substring(i, i + 2)
            if (di in setOf(
                    "->", "=>", "::", "==", "!=", "<=", ">=", "&&", "||",
                    "?:", "?.", "!!", "..", "+=", "-=", "*=", "/=", "%=",
                    "++", "--", "<<", ">>", "<>"
                )
            ) return i + 2
        }
        return if (s[i] in setOf('+', '-', '*', '/', '%', '=', '<', '>', '!', '&', '|', '^', '~', '?')) {
            i + 1
        } else {
            i
        }
    }

    private fun findBalancedBracketEnd(s: String, openIdx: Int, openChar: Char, closeChar: Char): Int {
        val n = s.length
        var depth = 0
        var i = openIdx
        while (i < n) {
            val c = s[i]
            if (c == '"' || c == '\'') {
                i = scanSimpleQuotedString(s, i, c)
                continue
            }
            if (c == openChar) depth++
            else if (c == closeChar) {
                depth--
                if (depth == 0) return i + 1
            }
            i++
        }
        return n
    }

    private fun peekNextNonWhitespace(s: String, start: Int): Char {
        var i = start
        val n = s.length
        while (i < n && s[i].isWhitespace()) i++
        return if (i < n) s[i] else '\u0000'
    }

    private fun isAtLineStart(s: String, idx: Int): Boolean {
        return idx == 0 || s[idx - 1] == '\n'
    }

    private fun isOnlyHorizontalSpaceBeforeOnLine(s: String, idx: Int): Boolean {
        var p = idx - 1
        while (p >= 0 && s[p] != '\n') {
            if (s[p] != ' ' && s[p] != '\t') return false
            p--
        }
        return true
    }

    private fun isAllCapsConstant(word: String): Boolean {
        if (word.length < 2) return false
        var hasUpper = false
        for (ch in word) {
            if (ch in 'a'..'z') return false
            if (ch in 'A'..'Z') hasUpper = true
            else if (!ch.isDigit() && ch != '_') return false
        }
        return hasUpper
    }
}
