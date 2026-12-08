package com.abelcrvg.noticiashoje.data

/**
 * Cor de marca característica de cada fonte conhecida, em ARGB.
 *
 * É usada no selo/nome da fonte nos cards, no briefing, no filtro de
 * fontes, no grupo "+N fontes", nas configurações e no cabeçalho do
 * leitor, sempre com ajuste de contraste que preserva o matiz para os
 * temas claro/escuro. Notícia lida usa a mesma cor esmaecida, para
 * continuar identificável sem parecer não lida. Fonte personalizada
 * não tem cor própria e usa a cor primária do app.
 *
 * Os tons são propositalmente saturados e distintos entre si: vários
 * portais de tecnologia usam azul, então cada um ganha um azul/ciano/
 * índigo diferente para não parecer a cor primária padrão do app.
 */
fun sourceBrandColorArgb(sourceName: String): Int? {
    val name = normalizeForMatch(sourceName)
    return when {
        name == "g1" -> 0xFFD5000F.toInt() // vermelho do G1
        name.startsWith("uol") -> 0xFFFF6A00.toInt() // laranja do UOL
        name.startsWith("cnn") -> 0xFFE00000.toInt() // vermelho da CNN
        name.startsWith("agencia brasil") -> 0xFF007A87.toInt() // azul-petróleo
        name.startsWith("bbc") -> 0xFFD81E1E.toInt() // vermelho BBC News
        name == "ge" || name.startsWith("ge ") ||
            name.contains("globo esporte") -> 0xFF00A651.toInt() // verde do ge
        name.startsWith("tecnoblog") -> 0xFF5B3DF0.toInt() // índigo/violeta
        name.startsWith("canaltech") -> 0xFF00A6D6.toInt() // ciano
        name.startsWith("tecmundo") -> 0xFF0066FF.toInt() // azul vivo
        name.startsWith("ign") -> 0xFFF0162F.toInt() // vermelho do IGN
        name.startsWith("gamevicio") -> 0xFFF06400.toInt() // laranja forte
        name.startsWith("voxel") -> 0xFFA100F2.toInt() // roxo vivo
        else -> null
    }
}

/**
 * Cor característica dos links dentro do texto da matéria naquele
 * portal (ex.: no G1, frase com link fica vermelha; no UOL, laranja),
 * mesmo quando o HTML não traz cor inline explícita. Cor saturada
 * definida pelo próprio site no trecho manda sobre esta; cor neutra
 * herdada do corpo do texto não apaga a cor do portal. Fonte sem cor
 * conhecida retorna null e o leitor usa a cor primária do app.
 */
fun sourceLinkColorArgb(sourceName: String): Int? =
    sourceBrandColorArgb(sourceName)
