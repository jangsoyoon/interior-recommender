package com.swacademy.interior.board.domain

import com.swacademy.interior.analysis.domain.RoomProfile
import kotlin.math.sqrt

/** 공간 종류. 사진 속 가구 품목으로 짐작한다 (분석 결과에 공간 종류 칸이 따로 없다) */
enum class SpaceType {
    BEDROOM, WORKSPACE, DINING;

    companion object {
        private val byCategory = mapOf(
            "Beds" to BEDROOM, "Nightstands" to BEDROOM, "Dressers" to BEDROOM, "Vanities" to BEDROOM,
            "Desks" to WORKSPACE, "Desk Chairs" to WORKSPACE, "Bookcases" to WORKSPACE,
            "Tables" to DINING, "Chairs" to DINING, "Table & Chair Sets" to DINING,
            "Table Benches" to DINING, "Buffets & Sideboards" to DINING,
        )

        /** 가장 많이 나온 쪽. 같은 수면 먼저 나온 쪽, 단서가 없으면 null (어느 공간과도 비교한다) */
        fun guess(categories: List<String>): SpaceType? =
            categories.mapNotNull { byCategory[it] }
                .groupingBy { it }.eachCount()
                .maxByOrNull { it.value }?.key
    }
}

/**
 * 집 하나의 분위기. 공간 분석 결과에서 만든다.
 * @param palette 주된 색 + 포인트 색 (세이지 그린 침구처럼 작은 소품 색도 "색이 다른 집"을 가른다)
 * @param image 공간 사진의 CLIP 벡터 (길이 1). 없으면 태그로만 비교한다
 */
class HomeLook(
    val space: SpaceType?,
    val styles: Set<String>,
    val palette: Set<String>,
    private val image: FloatArray? = null,
) {
    /** 두 사진의 코사인. 둘 중 하나라도 벡터가 없거나 차원이 다르면 null */
    fun imageSimilarity(other: HomeLook): Double? {
        val a = image ?: return null
        val b = other.image ?: return null
        if (a.size != b.size) return null
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        return if (na == 0.0 || nb == 0.0) null else dot / (sqrt(na) * sqrt(nb))
    }

    fun isSameSpaceAs(other: HomeLook): Boolean = space == null || other.space == null || space == other.space

    companion object {
        fun of(profile: RoomProfile, image: FloatArray? = null) = HomeLook(
            space = SpaceType.guess(profile.furniture.map { it.category }),
            styles = profile.styles,
            palette = profile.colors + profile.accentColors,
            image = image,
        )
    }
}

/** 내 집과 비교했을 때 무엇이 다른지 */
enum class LookDifference {
    /** 스타일도 색도 비슷하다 */
    SAME_FEEL,

    /** 스타일은 비슷하고 색만 다르다 (원목·미니멀 그대로, 침구만 세이지 그린) */
    ONLY_COLOR,

    /** 색은 비슷하고 스타일만 다르다 (같은 원목·브라운인데 재팬디) */
    ONLY_STYLE,

    /** 스타일도 색도 다르다 */
    BOTH,
}

/**
 * @param similarity 0~1 근처. 사진 벡터가 있으면 사진 0.7 + 태그 0.3, 없으면 태그만
 * @param newStyles 이 집에만 있는 스타일, newColors 이 집에만 있는 색 (화면에서 "다른 점"으로 강조)
 */
class LookComparison(
    val similarity: Double,
    val difference: LookDifference,
    val newStyles: Set<String>,
    val newColors: Set<String>,
)

/** 다른 집 구경에서 어떤 집을 먼저 보여 줄지 */
enum class HomeFeedMode {
    /** 우리 집과 비슷한 집부터 */
    SIMILAR,

    /** 스타일도 색도 다른 집 (같은 공간 종류 안에서). 가장 다른 집부터 */
    DIFFERENT,

    /** 스타일이나 색 한 가지만 다른 집. 따라 하기 쉬운 "한 걸음" */
    ONE_STEP,
}

/**
 * 집끼리 분위기 비교와 피드 순서.
 * 비슷한 집만 보여 주면 금방 지루해지고 취향이 넓어질 기회가 없다 (추천의 다양성·의외성 문제).
 * 그렇다고 아무 집이나 섞으면 쓸모가 없어서, 같은 공간 종류 안에서 "무엇이 다른지"를 말할 수 있는 집만 고른다.
 */
object HomeMatching {
    /** 태그 겹침(자카드)이 이 값 이상이면 "비슷하다" */
    const val SAME_THRESHOLD = 0.5

    /** 사진 벡터가 있을 때 비슷함에서 사진이 차지하는 몫 */
    const val IMAGE_WEIGHT = 0.7

    fun compare(mine: HomeLook, theirs: HomeLook): LookComparison {
        val styleOverlap = jaccard(mine.styles, theirs.styles)
        val paletteOverlap = jaccard(mine.palette, theirs.palette)
        val tags = (styleOverlap + paletteOverlap) / 2
        val similarity = mine.imageSimilarity(theirs)?.let { IMAGE_WEIGHT * it + (1 - IMAGE_WEIGHT) * tags } ?: tags
        val sameStyle = styleOverlap >= SAME_THRESHOLD
        val samePalette = paletteOverlap >= SAME_THRESHOLD
        val difference = when {
            sameStyle && samePalette -> LookDifference.SAME_FEEL
            sameStyle -> LookDifference.ONLY_COLOR
            samePalette -> LookDifference.ONLY_STYLE
            else -> LookDifference.BOTH
        }
        return LookComparison(similarity, difference, theirs.styles - mine.styles, theirs.palette - mine.palette)
    }

    /**
     * 같은 공간 종류(모르면 통과)의 후보만 비교해서 모드에 맞게 고른다.
     *  - SIMILAR: 비슷한 순
     *  - DIFFERENT: 스타일도 색도 다른 집만, 가장 다른 순
     *  - ONE_STEP: 한 가지만 다른 집만, 그중 비슷한 순 (나머지가 가장 닮은 집이 따라 하기 쉽다)
     */
    fun <T> pick(mine: HomeLook, candidates: List<T>, lookOf: (T) -> HomeLook, mode: HomeFeedMode, limit: Int): List<Pair<T, LookComparison>> {
        val scored = candidates
            .filter { mine.isSameSpaceAs(lookOf(it)) }
            .map { it to compare(mine, lookOf(it)) }
        val ordered = when (mode) {
            HomeFeedMode.SIMILAR -> scored.sortedByDescending { it.second.similarity }
            HomeFeedMode.DIFFERENT -> scored
                .filter { it.second.difference == LookDifference.BOTH }
                .sortedBy { it.second.similarity }
            HomeFeedMode.ONE_STEP -> scored
                .filter { it.second.difference == LookDifference.ONLY_COLOR || it.second.difference == LookDifference.ONLY_STYLE }
                .sortedByDescending { it.second.similarity }
        }
        return ordered.take(limit)
    }

    /** 둘 다 비었으면 같다고 본다 (모르는 것끼리는 다르다고 할 근거가 없다) */
    fun jaccard(a: Set<String>, b: Set<String>): Double =
        if (a.isEmpty() && b.isEmpty()) 1.0 else (a intersect b).size.toDouble() / (a union b).size
}
