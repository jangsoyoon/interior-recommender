package com.swacademy.interior.recommendation.domain

/** "다른 후보" 방향: 기준 상품에서 무엇을 바꾸고 싶은지 */
enum class AlternativeDirection(val label: String) {
    CHEAPER("더 저렴한"),
    MORE_STORAGE("수납이 더 많은"),
    LIGHTER("더 밝은 색"),
    DARKER("더 어두운 색"),
    SMALLER("더 작은"),
    BIGGER("더 큰"),
    EASIER_ASSEMBLY("조립이 더 쉬운");

    companion object {
        fun of(raw: String?): AlternativeDirection? = entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

/** 기준 상품과 후보 하나 (스펙은 없을 수 있다) */
class SpecProduct(val product: Product, val spec: ProductSpec?)

/**
 * 다른 후보 규칙: 후보가 정말 그 방향으로 나은지 숫자로 판단하고, 차이를 사람이 읽을 문장으로 만든다.
 * 모르는 값(스펙 없음)으로는 "낫다"고 하지 않는다 → 도우미가 짐작으로 고르는 일을 막는다
 */
object AlternativePolicy {
    /** 가격·크기는 이만큼 이상 달라야 "더 ~한"으로 본다 */
    private const val MEANINGFUL = 0.15
    private val ASSEMBLY_RANK = mapOf("none" to 0, "easy" to 1, "hard" to 2)

    /** 기준 상품에 이 방향을 비교할 값이 있는지 (없으면 후보를 고를 수 없다) */
    fun comparable(base: SpecProduct, direction: AlternativeDirection): Boolean {
        val s = base.spec
        return when (direction) {
            AlternativeDirection.CHEAPER -> base.product.price != null
            AlternativeDirection.MORE_STORAGE -> s?.storage != null || s?.compartments() != null
            AlternativeDirection.LIGHTER, AlternativeDirection.DARKER -> s?.tone != null
            AlternativeDirection.SMALLER, AlternativeDirection.BIGGER -> s?.footprint() != null || s?.widthCm != null
            AlternativeDirection.EASIER_ASSEMBLY -> s?.assembly in ASSEMBLY_RANK && s?.assembly != "none"
        }
    }

    /** 후보가 그 방향으로 나으면 차이 문장, 아니면 null */
    fun difference(base: SpecProduct, candidate: SpecProduct, direction: AlternativeDirection): String? {
        val b = base.spec
        val c = candidate.spec
        return when (direction) {
            AlternativeDirection.CHEAPER -> {
                val from = base.product.price?.krw ?: return null
                val to = candidate.product.price?.krw ?: return null
                if (to > from * (1 - MEANINGFUL)) null
                else "가격 %,d원 → %,d원 (%d%% 저렴)".format(from, to, Math.round((from - to) * 100.0 / from))
            }
            AlternativeDirection.MORE_STORAGE -> {
                if (b == null || c == null) return null
                val storageUp = b.storage != null && c.storage != null && c.storage > b.storage
                val sameStorage = b.storage == null || c.storage == null || c.storage == b.storage
                val bc = b.compartments()
                val cc = c.compartments()
                val moreCompartments = bc != null && cc != null && cc > bc
                val notFewer = bc == null || cc == null || cc >= bc
                if (!((storageUp && notFewer) || (sameStorage && moreCompartments))) return null
                listOfNotNull(
                    if (b.storage != null && c.storage != null) "수납 ${b.storage} → ${c.storage}/5" else null,
                    change("서랍", b.drawers, c.drawers),
                    change("선반", b.shelves, c.shelves),
                    change("문", b.doors, c.doors),
                ).joinToString(", ")
            }
            AlternativeDirection.LIGHTER, AlternativeDirection.DARKER -> {
                val from = b?.tone ?: return null
                val to = c?.tone ?: return null
                val ok = if (direction == AlternativeDirection.LIGHTER) to < from else to > from
                if (!ok) null else "밝기 $from → $to (1=밝음, 5=어두움)"
            }
            AlternativeDirection.SMALLER, AlternativeDirection.BIGGER -> {
                if (b == null || c == null) return null
                val smaller = direction == AlternativeDirection.SMALLER
                val bf = b.footprint()
                val cf = c.footprint()
                if (bf != null && cf != null) {
                    val ok = if (smaller) cf <= bf * (1 - MEANINGFUL) else cf >= bf * (1 + MEANINGFUL)
                    if (!ok) null else "크기 ${b.widthCm}×${b.depthCm} → ${c.widthCm}×${c.depthCm}cm (가로×깊이)"
                } else {
                    val bw = b.widthCm ?: return null
                    val cw = c.widthCm ?: return null
                    val ok = if (smaller) cw <= bw * (1 - MEANINGFUL) else cw >= bw * (1 + MEANINGFUL)
                    if (!ok) null else "가로 $bw → ${cw}cm"
                }
            }
            AlternativeDirection.EASIER_ASSEMBLY -> {
                val from = ASSEMBLY_RANK[b?.assembly] ?: return null
                val to = ASSEMBLY_RANK[c?.assembly] ?: return null
                if (to >= from) null else "조립 ${ASSEMBLY_KO[b!!.assembly]} → ${ASSEMBLY_KO[c!!.assembly]}"
            }
        }
    }

    /** 같은 방향으로 나은 후보끼리는 기준 상품과 스타일·색·소재가 많이 겹치는 것, 그다음 인기 순 */
    fun closeness(base: Product, candidate: Product): Int {
        val a = base.attributes
        val c = candidate.attributes
        return (a.styles intersect c.styles).size * 3 +
            (a.colors.map { it.base }.toSet() intersect c.colors.map { it.base }.toSet()).size * 2 +
            (a.materials intersect c.materials).size
    }

    private fun change(label: String, from: Int?, to: Int?): String? =
        if (from == null || to == null || from == to) null else "$label $from → $to"

    private val ASSEMBLY_KO = mapOf("none" to "완제품", "easy" to "쉬움", "hard" to "어려움")
}
