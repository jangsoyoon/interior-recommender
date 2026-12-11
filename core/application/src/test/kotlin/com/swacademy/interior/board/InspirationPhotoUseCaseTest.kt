package com.swacademy.interior.board

import com.swacademy.interior.analysis.application.port.`in`.GetRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.analysis.application.port.`in`.RecordRoomAnalysisResultUseCase
import com.swacademy.interior.analysis.domain.RoomFurniture
import com.swacademy.interior.analysis.domain.RoomProfile
import com.swacademy.interior.analysis.application.port.out.AnalysisJobQueuePort
import com.swacademy.interior.analysis.application.port.out.PhotoKind
import com.swacademy.interior.analysis.application.port.out.PhotoStoragePort
import com.swacademy.interior.analysis.application.port.out.RoomAnalysisRepository
import com.swacademy.interior.analysis.application.port.out.StoredPhoto
import com.swacademy.interior.analysis.application.service.RoomAnalysisService
import com.swacademy.interior.analysis.application.service.RoomPhotoService
import com.swacademy.interior.analysis.application.port.`in`.GetRoomPhotoUseCase
import com.swacademy.interior.board.application.service.BoardPhotoProtection
import com.swacademy.interior.analysis.domain.AnalysisStatus
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.board.application.port.`in`.AddInspirationPhotoCommand
import com.swacademy.interior.board.application.port.`in`.CreateBoardCommand
import com.swacademy.interior.board.application.port.`in`.InspirationPhotoUseCase
import com.swacademy.interior.board.application.port.`in`.ManageBoardUseCase
import com.swacademy.interior.board.application.port.out.BoardRepository
import com.swacademy.interior.board.application.service.BoardService
import com.swacademy.interior.board.application.service.InspirationPhotoService
import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.BoardException
import com.swacademy.interior.board.domain.BoardKind
import com.swacademy.interior.board.domain.BoardPhotoKind
import com.swacademy.interior.recommendation.application.fake.FakeProductRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import com.swacademy.interior.board.domain.Visibility
import org.springframework.data.domain.Limit
import org.junit.jupiter.api.Test

/** 추구미 사진 UseCase. 인터페이스 기준으로만 테스트한다. */
class InspirationPhotoUseCaseTest {

    private val boards = PhotoTestBoardRepository()
    private val storage = InMemoryPhotoStorage()
    private val queue = RecordingJobQueue()
    private val analysisRepository = InMemoryRoomAnalysisRepository()
    private val analyses = RoomAnalysisService(analysisRepository, storage, queue)
    private val roomPhoto: GetRoomPhotoUseCase = RoomPhotoService(analysisRepository, storage, BoardPhotoProtection(boards))

    private val analysisView: GetRoomAnalysisUseCase = analyses
    private val worker: RecordRoomAnalysisResultUseCase = analyses
    private val manage: ManageBoardUseCase = BoardService(boards, FakeProductRepository(), analyses)
    private val photos: InspirationPhotoUseCase = InspirationPhotoService(boards, analyses, analyses, analyses, storage, analyses)

    private val me = "member-me"
    private val other = "member-other"

    private fun jpeg(marker: Byte = 7) = PhotoUpload("insp.jpg", "image/jpeg", ByteArray(100) { marker })

    private fun inspirationBoard() = manage.create(CreateBoardCommand(me, BoardKind.INSPIRATION, "추구미"))

    private fun upload(boardId: String, by: String = me, marker: Byte = 7) =
        photos.add(AddInspirationPhotoCommand(by, boardId, jpeg(marker)))

    @Test
    fun `추구미 보드에 사진을 올리면 분석이 요청되고 보드에 붙는다`() {
        val board = inspirationBoard()

        val analysis = upload(board.id)

        assertThat(analysis.status).isEqualTo(AnalysisStatus.PENDING)
        assertThat(queue.enqueued).containsExactly(analysis.id)
        assertThat(boards.findById(board.id)!!.photos().map { it.analysisId }).containsExactly(analysis.id)
    }

    @Test
    fun `실제 집 사진인지 스타일 사진인지 올릴 때 고르고, 내가 올린 사진만 나중에 고칠 수 있다`() {
        val board = inspirationBoard()

        val home = photos.add(AddInspirationPhotoCommand(me, board.id, jpeg(1), kind = BoardPhotoKind.MY_HOME))
        val style = upload(board.id, marker = 2)

        val saved = boards.findById(board.id)!!
        assertThat(saved.photoOf(home.id)!!.kind).isEqualTo(BoardPhotoKind.MY_HOME)
        assertThat(saved.photoOf(style.id)!!.kind).isEqualTo(BoardPhotoKind.STYLE)

        assertThat(photos.markPhoto(me, board.id, style.id, BoardPhotoKind.MY_HOME)).isTrue()
        assertThat(photos.markPhoto(me, board.id, style.id, BoardPhotoKind.MY_HOME)).isFalse()
        assertThat(boards.findById(board.id)!!.photoOf(style.id)!!.kind).isEqualTo(BoardPhotoKind.MY_HOME)
        assertThat(BoardPhotoKind.of("my_home")).isEqualTo(BoardPhotoKind.MY_HOME)
        assertThat(BoardPhotoKind.of(null)).isEqualTo(BoardPhotoKind.STYLE)
    }

    @Test
    fun `보드는 모두 사진을 모으므로 예전 우리 집 보드에도 사진을 올릴 수 있다`() {
        val home = manage.create(CreateBoardCommand(me, BoardKind.HOME, "침실"))

        val analysis = upload(home.id)

        assertThat(boards.findById(home.id)!!.photos().map { it.analysisId }).containsExactly(analysis.id)
        assertThat(queue.enqueued).containsExactly(analysis.id)
    }

    @Test
    fun `남의 보드에는 올릴 수 없다`() {
        val board = inspirationBoard()

        assertThatThrownBy { upload(board.id, by = other) }.isInstanceOf(BoardException.NotFound::class.java)
        manage.publish(me, board.id)
        assertThatThrownBy { upload(board.id, by = other) }.isInstanceOf(BoardException.NotOwner::class.java)
        assertThat(storage.storedCount()).isZero()
    }

    @Test
    fun `읽을 수 없는 사진은 거절하고 보드에 붙지 않는다`() {
        val board = inspirationBoard()
        storage.unreadable = true

        assertThatThrownBy { upload(board.id) }.isInstanceOf(RoomAnalysisException.InvalidPhoto::class.java)
        assertThat(boards.findById(board.id)!!.photos()).isEmpty()
    }

    @Test
    fun `주인은 비공개 보드의 사진을 볼 수 있고 남은 볼 수 없다`() {
        val board = inspirationBoard()
        val analysis = upload(board.id, marker = 9)

        assertThat(photos.photo(board.id, analysis.id, me).bytes).containsOnly(9)
        assertThatThrownBy { photos.photo(board.id, analysis.id, other) }.isInstanceOf(BoardException.NotFound::class.java)
        assertThatThrownBy { photos.photo(board.id, analysis.id, null) }.isInstanceOf(BoardException.NotFound::class.java)
    }

    @Test
    fun `보드는 그대로 나만 보고, 집 구경에 올린 사진 한 장만 남이 보고 저장할 수 있다`() {
        val board = inspirationBoard()
        val shown = photos.add(AddInspirationPhotoCommand(me, board.id, jpeg(1), shared = true))
        val kept = upload(board.id, marker = 2)

        assertThat(photos.photo(board.id, shown.id, other).contentType).isEqualTo("image/jpeg")
        assertThatThrownBy { photos.photo(board.id, kept.id, other) }.isInstanceOf(BoardException.PhotoNotFound::class.java)

        val theirs = manage.create(CreateBoardCommand(other, BoardKind.INSPIRATION, "저장"))
        assertThat(photos.save(other, theirs.id, board.id, shown.id)).isTrue()
        assertThatThrownBy { photos.save(other, theirs.id, board.id, kept.id) }.isInstanceOf(BoardException.PhotoNotFound::class.java)

        assertThat(photos.sharePhoto(me, board.id, shown.id, false)).isTrue()
        assertThatThrownBy { photos.photo(board.id, shown.id, other) }.isInstanceOf(BoardException.NotFound::class.java)
    }

    @Test
    fun `공개하면 남도 사진을 볼 수 있다`() {
        val board = inspirationBoard()
        val analysis = upload(board.id)
        manage.publish(me, board.id)

        assertThat(photos.photo(board.id, analysis.id, other).contentType).isEqualTo("image/jpeg")
    }

    @Test
    fun `공개 보드를 통해 다른 보드의 사진을 꺼내 볼 수 없다`() {
        val open = inspirationBoard().also { manage.publish(me, it.id) }
        val secret = inspirationBoard()
        val secretPhoto = upload(secret.id)

        assertThatThrownBy { photos.photo(open.id, secretPhoto.id, other) }
            .isInstanceOf(BoardException.PhotoNotFound::class.java)
    }

    @Test
    fun `보드에 붙은 사진은 분석 id만으로는 받을 수 없고 보드 사진 API로만 받는다`() {
        val board = inspirationBoard()
        val analysis = upload(board.id)

        assertThatThrownBy { roomPhoto.photo(analysis.id, PhotoKind.ROOM) }
            .isInstanceOf(RoomAnalysisException.PhotoNotFound::class.java)
        assertThat(photos.photo(board.id, analysis.id, me).bytes).containsOnly(7)
    }

    @Test
    fun `빼면 보드에서 사라지고, 사진 파일과 분석 기록까지 지워진다`() {
        val board = inspirationBoard()
        val analysis = upload(board.id)
        val kept = upload(board.id)

        assertThat(photos.remove(me, board.id, analysis.id)).isTrue()
        assertThat(photos.remove(me, board.id, analysis.id)).isFalse()

        assertThatThrownBy { photos.photo(board.id, analysis.id, me) }.isInstanceOf(BoardException.PhotoNotFound::class.java)
        assertThatThrownBy { analysisView.get(analysis.id) }.isInstanceOf(RoomAnalysisException.NotFound::class.java)
        assertThat(storage.storedCount()).isEqualTo(1)
        assertThat(photos.photo(board.id, kept.id, me)).isNotNull()
    }

    @Test
    fun `남의 공개 보드 사진을 내 보드에 저장하면 원래 사진을 함께 쓰고, 저장한 것을 빼도 원래 사진은 지워지지 않는다`() {
        val theirs = manage.create(CreateBoardCommand(other, BoardKind.INSPIRATION, "남의 추구미")).also { manage.publish(other, it.id) }
        val original = upload(theirs.id, by = other)
        val mine = inspirationBoard()

        assertThat(photos.save(me, mine.id, theirs.id, original.id)).isTrue()
        assertThat(photos.save(me, mine.id, theirs.id, original.id)).isFalse()
        val saved = boards.findById(mine.id)!!.photoOf(original.id)!!
        assertThat(saved.isSaved()).isTrue()
        assertThat(saved.savedFromBoardId).isEqualTo(theirs.id)
        assertThat(photos.photo(mine.id, original.id, me)).isNotNull()

        assertThat(photos.remove(me, mine.id, original.id)).isTrue()
        assertThat(analysisView.get(original.id)).isNotNull()
        assertThat(photos.photo(theirs.id, original.id, me)).isNotNull()
    }

    @Test
    fun `저장 해제하면 내 보드들에서 저장한 사진만 빠지고, 직접 올린 사진과 원래 사진은 남는다`() {
        val theirs = manage.create(CreateBoardCommand(other, BoardKind.INSPIRATION, "남의 추구미")).also { manage.publish(other, it.id) }
        val original = upload(theirs.id, by = other)
        val first = inspirationBoard()
        val second = inspirationBoard()
        photos.save(me, first.id, theirs.id, original.id)
        photos.save(me, second.id, theirs.id, original.id)
        val myOwn = upload(first.id, by = me)

        assertThat(photos.unsave(me, original.id)).isEqualTo(2)
        assertThat(boards.findById(first.id)!!.hasPhoto(original.id)).isFalse()
        assertThat(boards.findById(second.id)!!.hasPhoto(original.id)).isFalse()
        assertThat(photos.unsave(me, myOwn.id)).isZero()
        assertThat(boards.findById(first.id)!!.hasPhoto(myOwn.id)).isTrue()
        assertThat(boards.findById(theirs.id)!!.hasPhoto(original.id)).isTrue()
    }

    @Test
    fun `비공개 보드의 사진은 저장할 수 없고, 남의 보드에는 저장할 수 없다`() {
        val hidden = manage.create(CreateBoardCommand(other, BoardKind.INSPIRATION, "비공개"))
        val photo = upload(hidden.id, by = other)
        val mine = inspirationBoard()
        val theirs = manage.create(CreateBoardCommand(other, BoardKind.INSPIRATION, "남의 것")).also { manage.publish(other, it.id) }

        assertThatThrownBy { photos.save(me, mine.id, hidden.id, photo.id) }.isInstanceOf(BoardException.NotFound::class.java)
        assertThatThrownBy { photos.save(me, theirs.id, mine.id, photo.id) }.isInstanceOf(BoardException::class.java)
    }

    @Test
    fun `남은 내 사진을 뺄 수 없고 파일도 그대로다`() {
        val board = inspirationBoard().also { manage.publish(me, it.id) }
        val analysis = upload(board.id)

        assertThatThrownBy { photos.remove(other, board.id, analysis.id) }.isInstanceOf(BoardException.NotOwner::class.java)
        assertThat(storage.storedCount()).isEqualTo(1)
    }

    private val chair = RoomFurniture("Chairs", colors = setOf("Brown"), box = listOf(0.1, 0.4, 0.3, 0.9))
    private val lamp = RoomFurniture("Table Lamps")

    @Test
    fun `분석이 끝난 사진에서는 가구와 그 가구를 잘라낸 벡터를 꺼낼 수 있다`() {
        val board = inspirationBoard()
        val analysis = upload(board.id)
        worker.complete(analysis.id, RoomProfile(furniture = listOf(chair, lamp)), null, listOf(floatArrayOf(0.6f, 0.8f), null))

        val first = photos.piece(board.id, analysis.id, 0, me)
        val second = photos.piece(board.id, analysis.id, 1, me)

        assertThat(first.furniture.category).isEqualTo("Chairs")
        assertThat(first.image).containsExactly(0.6f, 0.8f)
        assertThat(second.image).isNull()
        assertThatThrownBy { photos.piece(board.id, analysis.id, 2, me) }.isInstanceOf(BoardException.PieceNotFound::class.java)
    }

    @Test
    fun `분석 전이면 가구를 꺼낼 수 없고, 비공개 보드의 가구는 남에게 보이지 않는다`() {
        val board = inspirationBoard()
        val analysis = upload(board.id)

        assertThatThrownBy { photos.piece(board.id, analysis.id, 0, me) }.isInstanceOf(BoardException.PhotoNotAnalyzed::class.java)

        worker.complete(analysis.id, RoomProfile(furniture = listOf(chair)))
        assertThatThrownBy { photos.piece(board.id, analysis.id, 0, other) }.isInstanceOf(BoardException.NotFound::class.java)
        manage.publish(me, board.id)
        assertThat(photos.piece(board.id, analysis.id, 0, other).furniture.category).isEqualTo("Chairs")
    }

    @Test
    fun `보드를 지우면 올린 사진 파일과 분석이 모두 지워진다`() {
        val board = inspirationBoard()
        val first = upload(board.id)
        val second = upload(board.id)
        val elsewhere = upload(inspirationBoard().id)

        manage.delete(me, board.id)

        assertThatThrownBy { analysisView.get(first.id) }.isInstanceOf(RoomAnalysisException.NotFound::class.java)
        assertThatThrownBy { analysisView.get(second.id) }.isInstanceOf(RoomAnalysisException.NotFound::class.java)
        assertThat(analysisView.get(elsewhere.id)).isNotNull()
        assertThat(storage.storedCount()).isEqualTo(1)
    }
}

private class PhotoTestBoardRepository : BoardRepository {
    private val store = linkedMapOf<String, Board>()
    override fun save(board: Board): Board = board.also { store[it.id] = it }
    override fun findById(id: String): Board? = store[id]
    override fun findDistinctByPhotosSharedOrderByCreatedAtDesc(shared: Boolean, limit: Limit): List<Board> =
        store.values.filter { b -> b.photos().any { it.shared == shared } }.reversed().take(limit.max())
    override fun findByOwnerIdOrderByCreatedAtDesc(ownerId: String): List<Board> =
        store.values.filter { it.ownerId == ownerId }.reversed()

    override fun findByVisibilityOrderByCreatedAtDesc(visibility: Visibility, limit: Limit): List<Board> =
        store.values.filter { it.visibility == visibility }.reversed().take(limit.max())

    override fun findByOwnerIdInAndVisibilityOrderByCreatedAtDesc(ownerIds: Collection<String>, visibility: Visibility, limit: Limit): List<Board> =
        store.values.filter { it.ownerId in ownerIds && it.visibility == visibility }.reversed().take(limit.max())
    override fun delete(board: Board) {
        store.remove(board.id)
    }
    override fun existsByPhotosAnalysisId(analysisId: String): Boolean = store.values.any { it.hasPhoto(analysisId) }
    override fun findByPhotosAnalysisIdIn(analysisIds: Collection<String>): List<Board> = store.values.filter { b -> analysisIds.any(b::hasPhoto) }
}

private class InMemoryRoomAnalysisRepository : RoomAnalysisRepository {
    private val store = mutableMapOf<String, RoomAnalysis>()
    override fun save(analysis: RoomAnalysis): RoomAnalysis = analysis.also { store[it.id] = it }
    override fun findById(id: String): RoomAnalysis? = store[id]
    override fun delete(analysis: RoomAnalysis) {
        store.remove(analysis.id)
    }
}

/** 올린 바이트를 그대로 들고 있는 저장소 (실제 저장소는 메타데이터를 지운 JPEG로 바꾼다) */
private class InMemoryPhotoStorage : PhotoStoragePort {
    private val files = mutableMapOf<String, ByteArray>()
    var unreadable = false

    fun storedCount() = files.size

    override fun store(analysisId: String, kind: PhotoKind, photo: PhotoUpload): String {
        require(!unreadable) { "읽을 수 없는 사진" }
        val path = "/mem/$analysisId/${kind.fileStem}.jpg"
        files[path] = photo.bytes
        return path
    }

    override fun read(path: String): StoredPhoto? = files[path]?.let { StoredPhoto(it, "image/jpeg") }

    override fun deleteAll(analysisId: String) {
        files.keys.removeIf { it.startsWith("/mem/$analysisId/") }
    }
}

private class RecordingJobQueue : AnalysisJobQueuePort {
    val enqueued = mutableListOf<String>()
    override fun enqueue(analysisId: String) {
        enqueued += analysisId
    }
    override fun enqueueFind(analysisId: String, category: String) = Unit
}
