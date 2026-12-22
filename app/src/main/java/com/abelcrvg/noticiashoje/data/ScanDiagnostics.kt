package com.abelcrvg.noticiashoje.data

import java.util.concurrent.ConcurrentHashMap

/**
 * Relatório da última varredura da homepage de uma fonte: quantos links
 * foram lidos, quantas notícias foram aceitas e uma amostra de links do
 * próprio portal que TÊM cara de manchete mas foram ignorados pelas
 * regras de caminho. Serve para enxergar, na tela de saúde das fontes,
 * o que a varredura está deixando de fora.
 */
data class HomepageScanReport(
    val sourceName: String,
    val pageUrl: String,
    val linksRead: Int,
    val accepted: Int,
    val ignoredHeadlineLike: Int,
    /** Pares (texto do link, host + caminho) ignorados, em ordem de aparição. */
    val ignoredSamples: List<Pair<String, String>>,
    val atMillis: Long
)

/** Guarda em memória o último relatório de cada fonte (esta sessão). */
object ScanDiagnostics {
    private val reports = ConcurrentHashMap<String, HomepageScanReport>()

    fun record(report: HomepageScanReport) {
        reports[report.sourceName] = report
    }

    fun get(sourceName: String): HomepageScanReport? = reports[sourceName]
}
