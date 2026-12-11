package com.swacademy.interior.analysis.domain

import kotlin.math.ceil
import kotlin.math.roundToInt

/** 견주는 갈래: 스타일 · 색 · 소재 */
enum class TasteAspect { STYLE, COLOR, MATERIAL }

/**
 * 취향에서 본 태그 하나.
 * @param count 그 태그가 나온 보드 사진 수 (내 공간에만 있는 태그면 0)
 */
data class TasteTag(val aspect: TasteAspect, val value: String, val count: Int)

/**
 * 보드 사진에는 자주 나오는데 내 공간에는 없는 가구 품목 → 채우면 취향에 가까워지는 품목.
 * @param materials 보드 사진 속 그 품목에 자주 쓰인 소재 (많은 순, 최대 2개)
 * @param colors 보드 사진 속 그 품목의 색 (많은 순, 최대 2개)
 */
data class PieceSuggestion(val category: String, val count: Int, val materials: List<String>, val colors: List<String>)

/**
 * 취향 보드(사진 여러 장)와 내 공간 사진 하나를 견준 결과. 계산만 하고 말은 하지 않는다
 * (도우미가 이 숫자로 설명하고, 채울 품목으로 상품을 찾는다).
 *
 * - 자주 나온 태그: 보드 사진의 30% 이상에 나온 스타일·색·소재. 사진이 3장 이상이면 적어도 2장 (한 장에만 나온 건 우연일 수 있다),
 *   1~2장이면 1장
 * - shared: 자주 나온 태그 중 내 공간에도 있는 것 / missing: 내 공간에 없는 것
 * - roomOnly: 내 공간에만 있고 보드에는 한 번도 없는 스타일·색 (취향과 어긋날 수 있는 것)
 * - matchPercent: 자주 나온 태그를 나온 횟수로 무게를 두어, 그중 내 공간에도 있는 몫
 * - suggestions: 보드 사진에 자주 나오는데 내 공간(지금 방 가구)에 없는 품목
 */
data class TasteGap(
    val photoCount: Int,
    val matchPercent: Int,
    val shared: List<TasteTag>,
    val missing: List<TasteTag>,
    val roomOnly: List<TasteTag>,
    val suggestions: List<PieceSuggestion>,
) {
    companion object {
        const val FREQUENT_SHARE = 0.3
        private const val TAGS_PER_ASPECT = 6
        private const val ROOM_ONLY_LIMIT = 4
        private const val SUGGESTION_LIMIT = 5

        fun compare(board: List<RoomProfile>, room: RoomProfile): TasteGap {
            require(board.isNotEmpty()) { "견줄 보드 사진이 없습니다" }
            val threshold = if (board.size <= 2) 1 else maxOf(2, ceil(board.size * FREQUENT_SHARE).toInt())
            val roomFurniture = room.furniture.filter { it.source != "mood" }
            val roomTags = mapOf(
                TasteAspect.STYLE to room.styles,
                TasteAspect.COLOR to room.colors + room.accentColors,
                TasteAspect.MATERIAL to room.materials + roomFurniture.flatMap { it.materials },
            )

            // 사진마다 한 번만 센다 (한 사진에 원목 가구가 셋이어도 1)
            fun counts(pick: (RoomProfile) -> Collection<String>): Map<String, Int> =
                board.flatMap { pick(it).toSet() }.groupingBy { it }.eachCount()
            val boardCounts = mapOf(
                TasteAspect.STYLE to counts { it.styles },
                TasteAspect.COLOR to counts { it.colors + it.accentColors },
                TasteAspect.MATERIAL to counts { it.materials + it.furniture.flatMap { f -> f.materials } },
            )

            val frequent = TasteAspect.entries.flatMap { aspect ->
                boardCounts.getValue(aspect).filter { it.value >= threshold }
                    .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                    .take(TAGS_PER_ASPECT)
                    .map { TasteTag(aspect, it.key, it.value) }
            }
            val (shared, missing) = frequent.partition { it.value in roomTags.getValue(it.aspect) }
            val roomOnly = listOf(TasteAspect.STYLE, TasteAspect.COLOR).flatMap { aspect ->
                roomTags.getValue(aspect).filter { it !in boardCounts.getValue(aspect) }.sorted().map { TasteTag(aspect, it, 0) }
            }.take(ROOM_ONLY_LIMIT)
            val total = frequent.sumOf { it.count }
            val matchPercent = if (total == 0) 0 else (shared.sumOf { it.count } * 100.0 / total).roundToInt()

            val have = roomFurniture.map { it.category }.toSet()
            val pieces = board.flatMap { p -> p.furniture.map { it.category }.toSet() }.groupingBy { it }.eachCount()
            val suggestions = pieces.filter { it.value >= threshold && it.key !in have }
                .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(SUGGESTION_LIMIT)
                .map { (category, count) ->
                    val same = board.flatMap { p -> p.furniture.filter { it.category == category } }
                    PieceSuggestion(category, count, top(same.flatMap { it.materials }), top(same.flatMap { it.colors }))
                }
            return TasteGap(board.size, matchPercent, shared, missing, roomOnly, suggestions)
        }

        private fun top(values: List<String>, n: Int = 2): List<String> =
            values.groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(n).map { it.key }
    }
}
