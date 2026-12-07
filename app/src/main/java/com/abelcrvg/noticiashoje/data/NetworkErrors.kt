package com.abelcrvg.noticiashoje.data

import kotlinx.coroutines.CancellationException
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.PortUnreachableException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** Categoria amigável de uma falha de atualização, sem detalhes técnicos crus. */
enum class SourceFailureKind {
    CONNECTION,
    TIMEOUT,
    BLOCKED,
    HTTP,
    EMPTY,
    UNKNOWN
}

data class SourceFailure(
    val kind: SourceFailureKind,
    val message: String,
    val retryable: Boolean = false,
    val httpCode: Int? = null
)

/** Erro HTTP sem URL/host na mensagem; o código é usado só para classificar. */
class HttpStatusException(val code: Int) : IOException("HTTP $code")

/** A página/feed respondeu, mas não rendeu manchetes aproveitáveis. */
class EmptySourceException(message: String) : Exception(message)

/**
 * Converte exceções de rede/HTTP em mensagens curtas em pt-BR.
 * Nunca reaproveita a mensagem crua da exceção (que pode trazer hostname,
 * URL ou texto em inglês do Android) na interface.
 */
fun Throwable.toSourceFailure(): SourceFailure {
    if (this is CancellationException) throw this

    var current: Throwable? = this
    while (current != null) {
        when (current) {
            is UnknownHostException,
            is ConnectException,
            is NoRouteToHostException,
            is PortUnreachableException,
            is SocketException,
            is EOFException,
            is SSLException -> return SourceFailure(
                kind = SourceFailureKind.CONNECTION,
                message = "Sem conexão ou DNS instável no momento.",
                retryable = true
            )

            is SocketTimeoutException -> return SourceFailure(
                kind = SourceFailureKind.TIMEOUT,
                message = "A conexão demorou demais para responder.",
                retryable = true
            )

            is InterruptedIOException -> return SourceFailure(
                kind = SourceFailureKind.TIMEOUT,
                message = "A conexão demorou demais para responder.",
                retryable = true
            )

            is HttpStatusException -> return httpFailure(current.code)
            is EmptySourceException -> return SourceFailure(
                kind = SourceFailureKind.EMPTY,
                message = "Não encontrei manchetes novas nesta fonte agora."
            )
        }
        current = current.cause
    }

    // Rede de segurança para exceções antigas/genéricas que só tragam texto.
    val raw = message.orEmpty()
    Regex("""HTTP\s+(\d{3})""", RegexOption.IGNORE_CASE)
        .find(raw)
        ?.groupValues
        ?.get(1)
        ?.toIntOrNull()
        ?.let { return httpFailure(it) }

    return when {
        "unable to resolve host" in raw.lowercase() ||
            "no address associated with hostname" in raw.lowercase() -> SourceFailure(
            kind = SourceFailureKind.CONNECTION,
            message = "Sem conexão ou DNS instável no momento.",
            retryable = true
        )

        "timeout" in raw.lowercase() || "timed out" in raw.lowercase() -> SourceFailure(
            kind = SourceFailureKind.TIMEOUT,
            message = "A conexão demorou demais para responder.",
            retryable = true
        )

        "nenhuma manchete" in raw.lowercase() ||
            "vazio" in raw.lowercase() -> SourceFailure(
            kind = SourceFailureKind.EMPTY,
            message = "Não encontrei manchetes novas nesta fonte agora."
        )

        this is IOException -> SourceFailure(
            kind = SourceFailureKind.CONNECTION,
            message = "Sem conexão ou DNS instável no momento.",
            retryable = true
        )

        else -> SourceFailure(
            kind = SourceFailureKind.UNKNOWN,
            message = "Não foi possível atualizar esta fonte agora."
        )
    }
}

private fun httpFailure(code: Int): SourceFailure = when (code) {
    401, 403, 451 -> SourceFailure(
        kind = SourceFailureKind.BLOCKED,
        message = "O site bloqueou ou limitou o acesso agora.",
        httpCode = code
    )

    408 -> SourceFailure(
        kind = SourceFailureKind.TIMEOUT,
        message = "A conexão demorou demais para responder.",
        retryable = true,
        httpCode = code
    )

    429 -> SourceFailure(
        kind = SourceFailureKind.HTTP,
        message = "O site limitou as tentativas por enquanto (HTTP 429).",
        retryable = true,
        httpCode = code
    )

    404, 410 -> SourceFailure(
        kind = SourceFailureKind.HTTP,
        message = "O endereço da fonte não foi encontrado (HTTP $code).",
        httpCode = code
    )

    502, 503, 504 -> SourceFailure(
        kind = SourceFailureKind.HTTP,
        message = "O site está indisponível no momento (HTTP $code).",
        retryable = true,
        httpCode = code
    )

    in 500..599 -> SourceFailure(
        kind = SourceFailureKind.HTTP,
        message = "O site está indisponível no momento (HTTP $code).",
        httpCode = code
    )

    else -> SourceFailure(
        kind = SourceFailureKind.HTTP,
        message = "O site respondeu com erro (HTTP $code).",
        httpCode = code
    )
}

/**
 * Aviso único para a tela inicial. Falhas de conexão de várias fontes viram
 * uma frase só, em vez de uma lista de erros técnicos por fonte.
 */
fun NewsResult.failureWarning(): String? {
    val failures = outcomes.mapNotNull { outcome ->
        outcome.failure?.let { failure -> outcome.sourceName to failure }
    }
    if (failures.isEmpty()) return null

    val lines = mutableListOf<String>()
    val connectionFailures = failures.filter { (_, failure) ->
        failure.kind == SourceFailureKind.CONNECTION ||
            failure.kind == SourceFailureKind.TIMEOUT
    }

    when {
        connectionFailures.size >= 2 -> {
            val names = connectionFailures.map { it.first }
            lines += "Conexão instável: não consegui atualizar ${names.size} fontes " +
                "agora (${formatSourceNames(names)})."
        }

        connectionFailures.size == 1 -> {
            val (name, failure) = connectionFailures.single()
            lines += "$name não atualizou agora: ${failure.message.lowercaseFirst()}"
        }
    }

    val otherFailures = failures.filterNot { it in connectionFailures }
    otherFailures
        .groupBy { (_, failure) -> failure.kind to failure.httpCode }
        .values
        .forEach { group ->
            if (group.size == 1) {
                val (name, failure) = group.single()
                lines += "$name não atualizou agora: ${failure.message.lowercaseFirst()}"
            } else {
                val names = group.map { it.first }
                lines += "Não consegui atualizar ${formatSourceNames(names)} agora: " +
                    pluralFailureReason(group.first().second)
            }
        }

    if (hasCachedItemsFromFailedSources) {
        lines += "As notícias já salvas continuam visíveis."
    }
    return lines.joinToString(" ")
}

private fun pluralFailureReason(failure: SourceFailure): String = when (failure.kind) {
    SourceFailureKind.BLOCKED -> "os sites bloquearam ou limitaram o acesso."
    SourceFailureKind.EMPTY -> "não encontrei manchetes novas nelas."
    SourceFailureKind.HTTP -> failure.httpCode?.let { code ->
        "os sites responderam com erro (HTTP $code)."
    } ?: "os sites responderam com erro."
    SourceFailureKind.CONNECTION,
    SourceFailureKind.TIMEOUT -> "a conexão está instável."
    SourceFailureKind.UNKNOWN -> "algo deu errado na atualização."
}

private fun formatSourceNames(names: List<String>): String = when (names.size) {
    0 -> ""
    1 -> names.single()
    2 -> "${names[0]} e ${names[1]}"
    else -> names.dropLast(1).joinToString(", ") + " e " + names.last()
}

private fun String.lowercaseFirst(): String =
    replaceFirstChar { char -> char.lowercaseChar() }
