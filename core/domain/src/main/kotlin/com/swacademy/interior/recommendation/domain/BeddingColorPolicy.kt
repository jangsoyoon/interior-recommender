package com.swacademy.interior.recommendation.domain

/** 제안하는 색의 역할 */
enum class PaletteRole {
    /** 공간에 이미 있는 밝은 중립색과 같은 톤. 가장 무난하게 녹아든다 */
    TONAL,

    /** 공간에 없는 중립색이지만 같은 온도(따뜻함/차가움). 단조롭지 않게 한 단계 대비를 준다 */
    SOFT_CONTRAST,

    /** 포인트 색. 공간에 이미 있는 유채색을 이어 주거나, 없으면 공간 온도·스타일에 맞는 색 */
    ACCENT,
}

data class ColorSuggestion(val role: PaletteRole, val color: String, val reason: String)

/**
 * 공간 사진 분석 결과(큰 색상, 스타일)로 어울리는 침구 색을 제안한다.
 *
 * 색 조합에서 흔히 쓰는 세 가지를 규칙으로 옮겼다.
 *  1. 톤 맞춤: 공간의 중립색 중 가장 밝은 색 (침구는 면적이 커서 밝은 쪽이 방을 넓어 보이게 함)
 *  2. 부드러운 대비: 공간 온도와 같은 계열의 다른 중립색 (따뜻한 방 → 베이지, 차가운 방 → 그레이)
 *  3. 포인트: 공간에 유채색이 있으면 그 색을 침구로 반복하고(색을 두 번 이상 쓰면 의도한 배색으로 보임),
 *     없으면 따뜻한 방(나무·베이지)에는 그린, 차가운 방(그레이·화이트)에는 블루. 일부 스타일은 대표 색으로 바꾼다
 *
 * 값은 상품 태깅과 같은 표준 큰 색상 이름을 쓴다. 아직 사람 판단 평가 전 규칙이다.
 */
object BeddingColorPolicy {

    /** 밝은 것부터. 톤 맞춤은 이 순서로 공간에 있는 첫 색을 고른다 */
    private val NEUTRALS_LIGHT_FIRST = listOf("White", "Beige", "Gray", "Brown", "Black")
    private val WARM = setOf("Brown", "Beige", "Red", "Orange", "Yellow", "Gold", "Pink")
    private val COOL = setOf("Gray", "Blue", "Green", "Purple", "Silver", "Black")
    private val CHROMATIC = listOf("Blue", "Green", "Pink", "Yellow", "Orange", "Red", "Purple")

    /** 스타일마다 자주 쓰는 포인트 색 (공간에 유채색이 없을 때만) */
    private val STYLE_ACCENT = linkedMapOf(
        "Bohemian" to "Orange",
        "Mid-Century Modern" to "Yellow",
        "Farmhouse" to "Blue",
        "French Country" to "Blue",
        "Art Deco" to "Green",
    )

    /**
     * 미니멀 공간은 스타일·온도로 정하는 기본 포인트 색을 넣지 않는다.
     * 다만 공간(또는 분위기 사진)에 이미 유채색이 있으면 그 색은 이어 준다 (사용자가 보여 준 색이니까).
     * 예전에는 미니멀이면 포인트를 통째로 빼서, 세이지·테라코타 분위기 사진을 올려도 흰색 하나만 남았다
     */
    private val NO_DEFAULT_ACCENT_STYLES = setOf("Minimalist")

    fun suggest(room: RoomContext): List<ColorSuggestion> {
        val colors = room.colors
        val warm = colors.count { it in WARM }
        val cool = colors.count { it in COOL }
        val isWarm = warm >= cool  // 같으면 따뜻한 쪽 (나무 바닥이 흔해서)
        val temperature = if (isWarm) "따뜻한" else "차가운"

        val result = mutableListOf<ColorSuggestion>()
        fun used(c: String) = result.any { it.color == c }

        // ① 톤 맞춤
        val tonal = NEUTRALS_LIGHT_FIRST.firstOrNull { it in colors }
        if (tonal != null) {
            result += ColorSuggestion(PaletteRole.TONAL, tonal, "공간의 $tonal 톤과 같아 차분하게 녹아들어요")
        } else {
            result += ColorSuggestion(PaletteRole.TONAL, "White", "공간에 중립색이 없어 어디에나 맞는 White를 기본으로 제안해요")
        }

        // ② 부드러운 대비: 같은 온도의 중립색. 공간에 없는 것을 먼저, 다 있으면 톤 맞춤과 다른 것
        // (방에 Brown·Beige·White가 다 있어도 White 이불 대신 Beige 이불은 충분한 대비다)
        val contrastOrder = if (isWarm) listOf("Beige", "White", "Brown") else listOf("Gray", "White", "Black")
        val contrast = contrastOrder.firstOrNull { it !in colors && !used(it) }
            ?: contrastOrder.firstOrNull { !used(it) }
        contrast?.let {
            result += ColorSuggestion(PaletteRole.SOFT_CONTRAST, it, "$temperature 공간과 같은 계열의 중립색이라 한 단계 깊이를 더해요")
        }

        // ③ 포인트 (온도 계산에는 포인트 색을 넣지 않는다: 작은 소품의 색이라 방 전체의 느낌을 바꾸지 않음)
        val allowDefaultAccent = room.styles.none { it in NO_DEFAULT_ACCENT_STYLES }
        accent(room, isWarm, allowDefaultAccent)?.takeIf { !used(it.color) }?.let { result += it }
        return result
    }

    private fun accent(room: RoomContext, isWarm: Boolean, allowDefault: Boolean): ColorSuggestion? {
        // 소품의 포인트 색(침구·쿠션·커튼)이 있으면 그게 가장 직접적인 단서다
        CHROMATIC.firstOrNull { it in room.accentColors }?.let {
            return ColorSuggestion(PaletteRole.ACCENT, it, "공간 소품에 있는 $it 포인트를 침구로 이어 줘요")
        }
        CHROMATIC.firstOrNull { it in room.colors }?.let {
            return ColorSuggestion(PaletteRole.ACCENT, it, "공간에 있는 $it 포인트를 침구로 한 번 더 이어 줘요")
        }
        if (!allowDefault) return null
        STYLE_ACCENT.entries.firstOrNull { it.key in room.styles }?.let { (style, color) ->
            return ColorSuggestion(PaletteRole.ACCENT, color, "$style 스타일에서 자주 쓰는 $color 포인트예요")
        }
        return if (isWarm) {
            ColorSuggestion(PaletteRole.ACCENT, "Green", "나무·베이지 톤과 잘 어울리는 Green 포인트예요")
        } else {
            ColorSuggestion(PaletteRole.ACCENT, "Blue", "그레이·화이트 공간에 생기를 주는 Blue 포인트예요")
        }
    }
}
