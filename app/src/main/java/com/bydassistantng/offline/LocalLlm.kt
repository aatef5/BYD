package com.bydassistantng.offline

@androidx.annotation.Keep
object LocalLlm {
    init { System.loadLibrary("command_llm") }
    /** Loads one model for one turn and frees it afterwards to leave room for speech recognition. */
    external fun complete(modelPath: String, prompt: String): String
}
