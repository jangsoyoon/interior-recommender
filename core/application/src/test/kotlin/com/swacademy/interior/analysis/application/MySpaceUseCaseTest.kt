package com.swacademy.interior.analysis.application

import com.swacademy.interior.analysis.application.port.`in`.DiscardRoomAnalysisUseCase
import com.swacademy.interior.analysis.application.port.`in`.EditMySpaceCommand
import com.swacademy.interior.analysis.application.port.`in`.MySpaceUseCase
import com.swacademy.interior.analysis.application.port.`in`.SaveMySpaceCommand
import com.swacademy.interior.analysis.application.port.out.AnalysisJobQueuePort
import com.swacademy.interior.analysis.application.port.out.MySpaceRepository
import com.swacademy.interior.analysis.application.port.out.PhotoKind
import com.swacademy.interior.analysis.application.port.out.PhotoStoragePort
import com.swacademy.interior.analysis.application.port.out.RoomAnalysisRepository
import com.swacademy.interior.analysis.application.port.out.StoredPhoto
import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.analysis.application.service.MySpaceService
import com.swacademy.interior.analysis.application.service.RoomAnalysisService
import com.swacademy.interior.analysis.domain.MySpace
import com.swacademy.interior.analysis.domain.RoomAnalysis
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.analysis.domain.SpaceType
import com.swacademy.interior.recommendation.domain.Audience
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 내 공간. UseCase 인터페이스 기준으로만 테스트한다. */
class MySpaceUseCaseTest {

    private val analyses = SpaceTestAnalyses()
    private val storage = SpaceTestStorage()
    private val spaceRepository = SpaceTestSpaces()
    private val mySpaces: MySpaceUseCase = MySpaceService(spaceRepository, analyses, storage)
    private val discard: DiscardRoomAnalysisUseCase = RoomAnalysisService(analyses, storage, SpaceTestQueue, spaceRepository)

    private fun analysis(space: SpaceType? = null): RoomAnalysis =
        analyses.save(RoomAnalysis.request(RoomAnalysis.newId(), "/photos/room.jpg", null, space = space))

    @Test
    fun `이름 없이 저장하면 공간 종류로 이름을 붙이고, 같은 분석을 다시 저장해도 하나만 남는다`() {
        val bedroom = analysis(SpaceType.BEDROOM)

        val first = mySpaces.save(SaveMySpaceCommand("m1", bedroom.id))
        // 다시 저장하면 같은 객체의 이름이 바뀌므로, 처음 이름은 다시 저장하기 전에 확인한다
        assertThat(first.name).isEqualTo("우리 집 침실")
        val again = mySpaces.save(SaveMySpaceCommand("m1", bedroom.id, name = "안방"))

        assertThat(again.id).isEqualTo(first.id)
        assertThat(mySpaces.list("m1").map { it.name }).containsExactly("안방")
        assertThat(mySpaces.ofAnalysis("m1", bedroom.id)?.id).isEqualTo(first.id)
        assertThat(mySpaces.ofAnalysis("m2", bedroom.id)).isNull()
    }

    @Test
    fun `저장하며 고른 공간 종류와 고친 공간 종류는 분석에도 적혀 추천이 따라간다`() {
        val unknown = analysis()

        val saved = mySpaces.save(SaveMySpaceCommand("m1", unknown.id, space = SpaceType.LIVING))
        assertThat(saved.space).isEqualTo(SpaceType.LIVING)
        assertThat(analyses.findById(unknown.id)!!.space).isEqualTo(SpaceType.LIVING)

        val edited = mySpaces.edit(EditMySpaceCommand("m1", saved.id, name = "아이 방", space = SpaceType.BEDROOM, audience = Audience.KIDS))
        assertThat(edited.name).isEqualTo("아이 방")
        assertThat(analyses.findById(unknown.id)!!.space).isEqualTo(SpaceType.BEDROOM)
        assertThat(analyses.findById(unknown.id)!!.audience).isEqualTo(Audience.KIDS)
    }

    @Test
    fun `이름을 안 보내면 그대로, 빈 이름이면 공간 종류 이름으로`() {
        val saved = mySpaces.save(SaveMySpaceCommand("m1", analysis(SpaceType.DINING).id, name = "주방"))

        assertThat(mySpaces.edit(EditMySpaceCommand("m1", saved.id, null, SpaceType.DINING, null)).name).isEqualTo("주방")
        assertThat(mySpaces.edit(EditMySpaceCommand("m1", saved.id, " ", SpaceType.DINING, null)).name).isEqualTo("우리 집 다이닝·주방")
    }

    @Test
    fun `다른 회원의 내 공간은 고치거나 빼거나 사진을 볼 수 없다`() {
        val saved = mySpaces.save(SaveMySpaceCommand("m1", analysis().id))

        assertThatThrownBy { mySpaces.edit(EditMySpaceCommand("m2", saved.id, "남의 방", null, null)) }
            .isInstanceOf(RoomAnalysisException.SpaceNotFound::class.java)
        assertThatThrownBy { mySpaces.delete("m2", saved.id) }.isInstanceOf(RoomAnalysisException.SpaceNotFound::class.java)
        assertThatThrownBy { mySpaces.photo("m2", saved.id) }.isInstanceOf(RoomAnalysisException.SpaceNotFound::class.java)
        assertThat(mySpaces.photo("m1", saved.id).contentType).isEqualTo("image/jpeg")
    }

    @Test
    fun `내 공간에 저장해 둔 분석은 보드에서 사진을 빼도 지우지 않고, 내 공간에서 빼면 지울 수 있다`() {
        val home = analysis(SpaceType.BEDROOM)
        val saved = mySpaces.save(SaveMySpaceCommand("m1", home.id))

        discard.discard(home.id)
        assertThat(analyses.findById(home.id)).isNotNull()

        mySpaces.delete("m1", saved.id)
        discard.discard(home.id)
        assertThat(analyses.findById(home.id)).isNull()
    }

    @Test
    fun `같은 공간 종류에서 교체를 고르면 새 사진을 저장하고 예전 내 공간은 뺀다, 남의 것은 교체할 수 없다`() {
        val old = mySpaces.save(SaveMySpaceCommand("m1", analysis(SpaceType.BEDROOM).id, name = "안방"))
        val newer = analysis(SpaceType.BEDROOM)

        val replaced = mySpaces.save(SaveMySpaceCommand("m1", newer.id, replaceSpaceId = old.id))

        assertThat(mySpaces.list("m1").map { it.id }).containsExactly(replaced.id)
        assertThatThrownBy { mySpaces.save(SaveMySpaceCommand("m2", analysis().id, replaceSpaceId = replaced.id)) }
            .isInstanceOf(RoomAnalysisException.SpaceNotFound::class.java)
        assertThat(mySpaces.list("m2")).isEmpty()
    }

    @Test
    fun `같은 방(공간 종류와 쓰는 사람)이 이미 있으면 새로 저장할 수 없다`() {
        val bedroom = mySpaces.save(SaveMySpaceCommand("m1", analysis(SpaceType.BEDROOM).id))

        assertThatThrownBy { mySpaces.save(SaveMySpaceCommand("m1", analysis(SpaceType.BEDROOM).id)) }
            .isInstanceOf(RoomAnalysisException.SpaceTaken::class.java)
        // 저장하며 고른 공간 종류로도 막는다 (분석은 모르는 공간이어도)
        assertThatThrownBy { mySpaces.save(SaveMySpaceCommand("m1", analysis().id, space = SpaceType.BEDROOM)) }
            .isInstanceOf(RoomAnalysisException.SpaceTaken::class.java)
        assertThat(mySpaces.list("m1").map { it.id }).containsExactly(bedroom.id)
    }

    @Test
    fun `쓰는 사람이 다르거나 기타·모르는 공간이면 같은 방이 아니다, 다른 회원과도 겹치지 않는다`() {
        mySpaces.save(SaveMySpaceCommand("m1", analysis(SpaceType.BEDROOM).id))

        mySpaces.save(SaveMySpaceCommand("m1", analysis(SpaceType.BEDROOM).id, audience = Audience.KIDS))
        mySpaces.save(SaveMySpaceCommand("m1", analysis(SpaceType.OTHER).id))
        mySpaces.save(SaveMySpaceCommand("m1", analysis(SpaceType.OTHER).id))
        mySpaces.save(SaveMySpaceCommand("m1", analysis().id))
        mySpaces.save(SaveMySpaceCommand("m1", analysis().id))
        mySpaces.save(SaveMySpaceCommand("m2", analysis(SpaceType.BEDROOM).id))

        assertThat(mySpaces.list("m1")).hasSize(6)
        assertThat(mySpaces.list("m2")).hasSize(1)
    }

    @Test
    fun `같은 분석을 다시 저장하는 것은 같은 방 겹침이 아니다`() {
        val bedroom = analysis(SpaceType.BEDROOM)
        val first = mySpaces.save(SaveMySpaceCommand("m1", bedroom.id))

        val again = mySpaces.save(SaveMySpaceCommand("m1", bedroom.id, name = "안방"))

        assertThat(again.id).isEqualTo(first.id)
    }

    @Test
    fun `이미 있는 방으로 공간 종류를 고치면 막고, 자기 자신으로 고치는 것은 된다`() {
        mySpaces.save(SaveMySpaceCommand("m1", analysis(SpaceType.BEDROOM).id))
        val living = mySpaces.save(SaveMySpaceCommand("m1", analysis(SpaceType.LIVING).id))

        assertThatThrownBy { mySpaces.edit(EditMySpaceCommand("m1", living.id, null, SpaceType.BEDROOM, null)) }
            .isInstanceOf(RoomAnalysisException.SpaceTaken::class.java)
        assertThat(mySpaces.edit(EditMySpaceCommand("m1", living.id, "큰 거실", SpaceType.LIVING, null)).name).isEqualTo("큰 거실")
        assertThat(mySpaces.edit(EditMySpaceCommand("m1", living.id, null, SpaceType.BEDROOM, Audience.KIDS)).space).isEqualTo(SpaceType.BEDROOM)
    }

    @Test
    fun `없는 분석은 저장할 수 없고 이름은 30자까지`() {
        assertThatThrownBy { mySpaces.save(SaveMySpaceCommand("m1", "nope")) }
            .isInstanceOf(RoomAnalysisException.NotFound::class.java)
        assertThatThrownBy { mySpaces.save(SaveMySpaceCommand("m1", analysis().id, name = "가".repeat(MySpace.MAX_NAME + 1))) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}

private class SpaceTestAnalyses : RoomAnalysisRepository {
    private val store = mutableMapOf<String, RoomAnalysis>()
    override fun save(analysis: RoomAnalysis): RoomAnalysis = analysis.also { store[it.id] = it }
    override fun findById(id: String): RoomAnalysis? = store[id]
    override fun delete(analysis: RoomAnalysis) {
        store.remove(analysis.id)
    }
}

private class SpaceTestSpaces : MySpaceRepository {
    private val store = linkedMapOf<String, MySpace>()
    override fun save(space: MySpace): MySpace = space.also { store[it.id] = it }
    override fun findById(id: String): MySpace? = store[id]
    override fun findByMemberIdAndAnalysisId(memberId: String, analysisId: String): MySpace? =
        store.values.firstOrNull { it.memberId == memberId && it.analysisId == analysisId }
    override fun findByMemberIdOrderBySavedAtDesc(memberId: String): List<MySpace> =
        store.values.filter { it.memberId == memberId }.sortedByDescending { it.savedAt }
    override fun existsByAnalysisId(analysisId: String): Boolean = store.values.any { it.analysisId == analysisId }
    override fun delete(space: MySpace) {
        store.remove(space.id)
    }
}

private class SpaceTestStorage : PhotoStoragePort {
    override fun store(analysisId: String, kind: PhotoKind, photo: PhotoUpload): String = "/photos/$analysisId/${kind.fileStem}"
    override fun read(path: String): StoredPhoto = StoredPhoto(ByteArray(3), "image/jpeg")
    override fun deleteAll(analysisId: String) = Unit
}

private object SpaceTestQueue : AnalysisJobQueuePort {
    override fun enqueue(analysisId: String) = Unit
    override fun enqueueFind(analysisId: String, category: String) = Unit
}
