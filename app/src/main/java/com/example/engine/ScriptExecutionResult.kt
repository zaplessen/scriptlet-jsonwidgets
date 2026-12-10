package com.example.engine

enum class ConsoleLevel {
    INFO,
    WARN,
    ERROR
}

data class ConsoleEntry(
    val level: ConsoleLevel,
    val message: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class ScriptError(
    val message: String,
    val lineNumber: Int? = null,
    val lineSource: String? = null
)

data class ScriptExecutionResult(
    val widget: WidgetSpec?,
    val logs: List<ConsoleEntry>,
    val error: ScriptError?,
    val durationMs: Long
) {
    val isSuccess: Boolean get() = error == null
}
