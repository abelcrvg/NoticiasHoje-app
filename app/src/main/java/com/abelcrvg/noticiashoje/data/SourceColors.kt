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
        name.startsWith("folha") -> 0xFF2D6CB5.toInt() // azul
        name.startsWith("poder360") -> 0xFFC2185B.toInt() // magenta
        name.startsWith("metropoles") -> 0xFFD84315.toInt() // laranja-avermelhado
        name.startsWith("dw") -> 0xFF0277BD.toInt() // azul DW
        name.startsWith("exame") -> 0xFF5D4037.toInt() // marrom
        name.startsWith("espn") -> 0xFFD00000.toInt() // vermelho ESPN
        name.startsWith("olhar digital") -> 0xFF009688.toInt() // verde-água
        name.startsWith("adrenaline") -> 0xFFFFA000.toInt() // âmbar
        name.startsWith("nintendo blast") -> 0xFFE60012.toInt() // vermelho Nintendo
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
fun sourceLinkColorArgb(sourceName: String): Int? {
    val name = normalizeForMatch(sourceName)
    return when {
        name == "g1" -> 0xFFC4170C.toInt()
        name.startsWith("uol") -> 0xFFE85D00.toInt()
        name.startsWith("cnn") -> 0xFFCC0000.toInt()
        name.startsWith("agencia brasil") -> 0xFF006B7A.toInt()
        name.startsWith("bbc") -> 0xFFBB1919.toInt()
        // Verde do ge um pouco mais fechado que o do selo: no texto ele
        // continua verde vivo, sem o ajuste de contraste precisar lavar
        // ou escurecer demais para ficar legível no fundo claro.
        name == "ge" || name.startsWith("ge ") ||
            name.contains("globo esporte") -> 0xFF008A44.toInt()
        name.startsWith("tecnoblog") -> 0xFF4B2FE0.toInt()
        name.startsWith("canaltech") -> 0xFF0086B8.toInt()
        name.startsWith("tecmundo") -> 0xFF0057D9.toInt()
        name.startsWith("ign") -> 0xFFD9232E.toInt()
        name.startsWith("gamevicio") -> 0xFFE65100.toInt()
        name.startsWith("voxel") -> 0xFF8E24AA.toInt()
        else -> null
    }
}
