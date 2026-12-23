package app.meioorc.rolai

/**
 * Icone e cor de uma rolagem salva: conjuntos FECHADOS, guardados por id.
 *
 * Os ids e as cores sao os de `apps/web/src/macroLook.ts`, e os drawables
 * `ic_macro_*` sao gerados de la (`npm run build:icons -w @rolai/web`).
 * Mudou a lista em um lado, muda no outro — MacrosTest confere os icones.
 */
data class MacroLook(val icon: String? = null, val color: String? = null) {
    val isEmpty: Boolean get() = icon == null && color == null

    /** Escolher so um dos dois basta: o outro cai no primeiro da lista. */
    val iconRes: Int get() = (ICONS.firstOrNull { it.id == icon } ?: ICONS.first()).res
    val argb: Int get() = (COLORS.firstOrNull { it.id == color } ?: COLORS.first()).argb

    data class Icon(val id: String, val label: String, val res: Int)
    data class Tint(val id: String, val label: String, val argb: Int)

    companion object {
        val ICONS = listOf(
            Icon("dado", "dado", R.drawable.ic_macro_dado),
            Icon("espada", "espada", R.drawable.ic_macro_espada),
            Icon("alvo", "alvo", R.drawable.ic_macro_alvo),
            Icon("escudo", "escudo", R.drawable.ic_macro_escudo),
            Icon("fogo", "fogo", R.drawable.ic_macro_fogo),
            Icon("raio", "raio", R.drawable.ic_macro_raio),
            Icon("coracao", "coração", R.drawable.ic_macro_coracao),
            Icon("caveira", "caveira", R.drawable.ic_macro_caveira),
            Icon("olho", "olho", R.drawable.ic_macro_olho),
            Icon("bota", "bota", R.drawable.ic_macro_bota),
            Icon("conversa", "conversa", R.drawable.ic_macro_conversa),
            Icon("livro", "livro", R.drawable.ic_macro_livro),
            Icon("estrela", "estrela", R.drawable.ic_macro_estrela),
        )

        val COLORS = listOf(
            Tint("verde", "verde", 0xFF25C48F.toInt()),
            Tint("vermelho", "vermelho", 0xFFE5484D.toInt()),
            Tint("laranja", "laranja", 0xFFE8833A.toInt()),
            Tint("dourado", "dourado", 0xFFD9A441.toInt()),
            Tint("ciano", "ciano", 0xFF2BB5C4.toInt()),
            Tint("azul", "azul", 0xFF4A90E2.toInt()),
            Tint("roxo", "roxo", 0xFF9A6CF0.toInt()),
            Tint("rosa", "rosa", 0xFFDD5FA8.toInt()),
        )

        /** So o que existe nas listas; o resto (texto colado, versao futura)
         *  cai fora sem derrubar a rolagem. */
        fun clean(icon: String?, color: String?): MacroLook = MacroLook(
            icon?.takeIf { id -> ICONS.any { it.id == id } },
            color?.takeIf { id -> COLORS.any { it.id == id } },
        )
    }
}
