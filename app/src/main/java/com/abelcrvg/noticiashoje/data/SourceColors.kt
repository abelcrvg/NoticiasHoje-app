package com.abelcrvg.noticiashoje.data

/**
 * Cor de marca característica de cada fonte conhecida, em ARGB.
 *
 * É usada no nome da fonte nos cards, no briefing, no filtro de fontes
 * e no cabeçalho do leitor, sempre com ajuste de contraste para o tema
 * claro/escuro. Notícia lida continua em cinza. Fonte personalizada
 * não tem cor própria e usa a cor primária do app.
 */
fun sourceBrandColorArgb(sourceName: String): Int? {
    val name = normalizeForMatch(sourceName)
    return when {
        name == "g1" -> 0xFFC4170C.toInt() // vermelho do G1
        name.startsWith("uol") -> 0xFFE86A00.toInt() // laranja do UOL
        name.startsWith("cnn") -> 0xFFCC0000.toInt() // vermelho da CNN
        name.startsWith("agencia brasil") -> 0xFF005A9C.toInt()
        name.startsWith("bbc") -> 0xFFBB1919.toInt() // vermelho BBC News
        name == "ge" || name.startsWith("ge ") ||
            name.contains("globo esporte") -> 0xFF0A8A3A.toInt()
        name.startsWith("tecnoblog") -> 0xFF2545A8.toInt()
        name.startsWith("canaltech") -> 0xFF0077CC.toInt()
        name.startsWith("tecmundo") -> 0xFF1B6AC9.toInt()
        name.startsWith("ign") -> 0xFFD9232E.toInt() // vermelho do IGN
        name.startsWith("gamevicio") -> 0xFFE65100.toInt()
        name.startsWith("voxel") -> 0xFF8E24AA.toInt()
        else -> null
    }
}

/**
 * Cor característica dos links dentro do texto da matéria naquele
 * portal (ex.: no G1, frase com link fica vermelha), mesmo quando o
 * HTML não traz cor inline explícita. Se o site definir cor explícita
 * no trecho, ela manda sobre esta. Fonte sem cor conhecida retorna
 * null e o leitor usa a cor primária do app.
 */
fun sourceLinkColorArgb(sourceName: String): Int? =
    sourceBrandColorArgb(sourceName)
