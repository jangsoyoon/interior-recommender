package com.swacademy.interior.board.application.service

import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.board.application.port.`in`.BoardSaves
import com.swacademy.interior.board.application.port.`in`.MemberPins
import com.swacademy.interior.board.application.port.`in`.Pin
import com.swacademy.interior.board.application.port.`in`.PinDetail
import com.swacademy.interior.board.application.port.`in`.PinFeedUseCase
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardException
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.member.application.port.`in`.FollowUseCase
import com.swacademy.interior.member.application.port.`in`.MemberDirectoryUseCase
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class PinFeedService(
    private val boards: BoardRepository,
    private val members: MemberDirectoryUseCase,
    private val follows: FollowUseCase,
    private val analyses: GetRoomAnalysisUseCase,
) : PinFeedUseCase {

    override fun popular(limit: Int): List<Pin> =
        allPins().sortedWith(compareByDescending<Pin> { it.saveCount }.thenByDescending { it.photo.addedAt }).take(checked(limit))

    override fun recent(limit: Int): List<Pin> =
        allPins().sortedByDescending { it.photo.addedAt }.take(checked(limit))

    override fun pin(boardId: String, analysisId: String, viewerId: String?): PinDetail {
        val board = seeablePhotoBoard(boardId, analysisId, viewerId)
        val photo = board.photoOf(analysisId) ?: throw BoardException.PhotoNotFound(analysisId)
        val nickname = members.activeNicknames(listOf(board.ownerId))[board.ownerId] ?: throw BoardException.NotFound(boardId)
        val ownerBoards = boards.findByOwnerIdOrderByCreatedAtDesc(board.ownerId)
        val others = ownerBoards.flatMap { b -> b.sharedPhotos().map { b to it } }
            .filter { (_, p) -> p.analysisId != analysisId }
            .sortedByDescending { (_, p) -> p.addedAt }
            .take(MORE_FROM_OWNER)
        val counts = saveCounts(others.map { it.second.analysisId } + analysisId)
        fun pinOf(b: Board, p: com.swacademy.interior.board.domain.BoardPhoto) =
            Pin(b.id, b.title, p, b.ownerId, nickname, counts[p.analysisId] ?: 0)
        return PinDetail(
            pin = pinOf(board, photo),
            following = follows.isFollowing(viewerId, board.ownerId),
            mine = board.isOwnedBy(viewerId),
            moreFromOwner = others.map { (b, p) -> pinOf(b, p) },
        )
    }

    override fun similar(boardId: String, analysisId: String, viewerId: String?): List<Pin> {
        val board = seeablePhotoBoard(boardId, analysisId, viewerId)
        return similarTo(analysisId, board.ownerId)
    }

    override fun ofMember(memberId: String, viewerId: String?): MemberPins {
        val nickname = members.activeNicknames(listOf(memberId))[memberId] ?: throw BoardException.MemberNotFound(memberId)
        // 프로필(인스타 피드처럼): 이 회원이 집 구경에 올린 사진만
        val photos = boards.findByOwnerIdOrderByCreatedAtDesc(memberId)
            .flatMap { b -> b.sharedPhotos().map { b to it } }
            .sortedByDescending { (_, p) -> p.addedAt }
        val counts = saveCounts(photos.map { it.second.analysisId })
        return MemberPins(
            memberId = memberId,
            nickname = nickname,
            following = follows.isFollowing(viewerId, memberId),
            mine = viewerId == memberId,
            pins = photos.map { (b, p) -> Pin(b.id, b.title, p, memberId, nickname, counts[p.analysisId] ?: 0) },
        )
    }

    override fun boardSaves(boardId: String, viewerId: String?): BoardSaves {
        val board = boards.visibleBoard(boardId, viewerId)
        val own = board.ownPhotos().map { it.analysisId }
        // 내 보드에서 저장해 간 것만 센다 (같은 사진을 다른 곳에서 저장해 간 건 원래 올린 보드의 몫)
        val counts = boards.findByPhotosAnalysisIdIn(own.toSet()).distinctBy { it.id }
            .flatMap { b -> b.photos().filter { it.isSaved() && it.originBoardId(b.id) == boardId && it.analysisId in own } }
            .groupingBy { it.analysisId }
            .eachCount()
        return BoardSaves(boardId, counts)
    }

    override fun savedBy(memberId: String): Set<String> =
        boards.findByOwnerIdOrderByCreatedAtDesc(memberId)
            .filter { it.kind == BoardKind.INSPIRATION }
            .flatMap { b -> b.photos().map { it.analysisId } }
            .toSet()

    /** 분위기가 비슷한 다른 사람의 핀: 사진 벡터 코사인 유사도, 벡터가 없으면 스타일·색·소재 겹침 */
    private fun similarTo(analysisId: String, ownerId: String): List<Pin> {
        val base = analysisOf(analysisId) ?: return emptyList()
        // 같은 사진이 여러 핀에 있어도 분석은 한 번만 읽는다
        val candidates = allPins().filter { it.photo.analysisId != analysisId && it.ownerId != ownerId }.distinctBy { it.photo.analysisId }
        return candidates
            .map { pin -> pin to (analysisOf(pin.photo.analysisId)?.let { similarity(base, it) } ?: 0.0) }
            .sortedWith(compareByDescending<Pair<Pin, Double>> { it.second }.thenByDescending { it.first.photo.addedAt })
            .take(SIMILAR)
            .map { it.first }
    }

    private fun analysisOf(analysisId: String): RoomAnalysis? = runCatching { analyses.get(analysisId) }.getOrNull()

    private fun similarity(a: RoomAnalysis, b: RoomAnalysis): Double {
        val va = a.imageEmbedding()
        val vb = b.imageEmbedding()
        if (va != null && vb != null && va.size == vb.size) return cosine(va, vb)
        val ta = a.profile()?.let { it.styles + it.colors + it.materials }.orEmpty()
        val tb = b.profile()?.let { it.styles + it.colors + it.materials }.orEmpty()
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        return (ta intersect tb).size.toDouble() / (ta union tb).size
    }

    private fun cosine(a: FloatArray, b: FloatArray): Double {
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        return if (na == 0.0 || nb == 0.0) 0.0 else dot / (Math.sqrt(na) * Math.sqrt(nb))
    }

    /** 집 구경에 올린 사진 전부 (탈퇴한 회원 것은 빼고). 공개 단위는 보드가 아니라 사진 한 장 */
    private fun allPins(): List<Pin> {
        val found = boards.findDistinctByPhotosSharedOrderByCreatedAtDesc(true, Limit.of(SCAN_BOARDS))
        val nicknames = members.activeNicknames(found.map { it.ownerId }.distinct())
        val photos = found.filter { it.ownerId in nicknames }.flatMap { b -> b.sharedPhotos().map { b to it } }
        val counts = saveCounts(photos.map { it.second.analysisId })
        return photos.map { (b, p) -> Pin(b.id, b.title, p, b.ownerId, nicknames.getValue(b.ownerId), counts[p.analysisId] ?: 0) }
    }

    /** 사진마다 다른 보드에 저장된 수 */
    private fun saveCounts(analysisIds: List<String>): Map<String, Int> {
        if (analysisIds.isEmpty()) return emptyMap()
        val wanted = analysisIds.toSet()
        return boards.findByPhotosAnalysisIdIn(wanted).distinctBy { it.id }
            .flatMap { b -> b.photos().filter { it.isSaved() && it.analysisId in wanted } }
            .groupingBy { it.analysisId }
            .eachCount()
    }

    /** 사진이 붙은 보드. 주인이 아니면 집 구경에 올린 사진이어야 한다 (아니면 없는 것처럼) */
    private fun seeablePhotoBoard(boardId: String, analysisId: String, viewerId: String?): Board =
        boards.boardWithSeeablePhoto(boardId, analysisId, viewerId)

    private fun checked(limit: Int): Int {
        require(limit in 1..200) { "limit은 1~200 사이여야 합니다" }
        return limit
    }

    companion object {
        private const val SCAN_BOARDS = 300
        private const val MORE_FROM_OWNER = 12
        private const val SIMILAR = 24
    }
}
