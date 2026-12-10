package com.azeitao.vinyuimusic.di

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Buffer circular de diagnóstico em tempo real para o pré-carregamento.
 *
 * Existe para responder "por que a troca de música não ficou mais rápida?"
 * sem depender de logcat (indisponível no dispositivo) e sem um crash. Cada
 * decisão do prefetch é registrada com timestamp; o usuário copia o texto em
 * Settings › Diagnóstico e cola no chat.
 *
 * Fica desligado por padrão (zero custo quando off).
 */
object PreloadDiag {

    private const val MAX = 200
    private val lock = Any()
    private val buf = ArrayDeque<String>()

    @Volatile
    var enabled: Boolean = false

    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    /** Registra um evento. Silencioso e barato quando desligado. */
    fun log(tag: String, msg: String) {
        if (!enabled) return
        val line = "${fmt.format(Date())} [$tag] $msg"
        synchronized(lock) {
            if (buf.size >= MAX) buf.removeFirst()
            buf.addLast(line)
        }
    }

    /** Texto completo para copiar/colar. */
    fun dump(): String = synchronized(lock) {
        if (buf.isEmpty()) return "(vazio — nenhum evento registrado ainda)"
        buildString {
            appendLine("=== Spotui preload diag ===")
            appendLine("eventos: ${buf.size}/$MAX")
            appendLine("---")
            buf.forEach { appendLine(it) }
        }
    }

    fun clear() = synchronized(lock) { buf.clear() }
}