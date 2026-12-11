package com.swacademy.interior.analysis.application

import com.swacademy.interior.analysis.application.port.`in`.GuessSpaceUseCase
import com.swacademy.interior.analysis.application.port.`in`.PhotoUpload
import com.swacademy.interior.analysis.application.port.out.SpaceGuessPort
import com.swacademy.interior.analysis.application.service.GuessSpaceService
import com.swacademy.interior.analysis.domain.RoomAnalysisException
import com.swacademy.interior.analysis.domain.SpaceType
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** 사진으로 공간 종류 알아보기. UseCase 인터페이스 기준으로만 테스트한다. */
class GuessSpaceUseCaseTest {

    private class FixedGuesser(private val enabled: Boolean, private val answer: SpaceType?) : SpaceGuessPort {
        var calls = 0
        override fun isEnabled(): Boolean = enabled
        override fun guess(image: ByteArray, contentType: String): SpaceType? = answer.also { calls++ }
    }

    private fun jpeg(size: Int = 100) = PhotoUpload("room.jpg", "image/jpeg", ByteArray(size) { 1 })

    @Test
    fun `모델이 알아본 공간 종류를 돌려준다`() {
        val useCase: GuessSpaceUseCase = GuessSpaceService(FixedGuesser(true, SpaceType.BEDROOM))

        assertThat(useCase.guess(jpeg())).isEqualTo(SpaceType.BEDROOM)
    }

    @Test
    fun `모델이 꺼져 있으면 부르지 않고 모른다고 한다`() {
        val guesser = FixedGuesser(false, SpaceType.LIVING)
        val useCase: GuessSpaceUseCase = GuessSpaceService(guesser)

        assertThat(useCase.guess(jpeg())).isNull()
        assertThat(guesser.calls).isZero()
    }

    @Test
    fun `빈 파일, 2MB 넘는 사진, 이미지가 아닌 파일은 모델에 보내지 않는다`() {
        val guesser = FixedGuesser(true, SpaceType.LIVING)
        val useCase: GuessSpaceUseCase = GuessSpaceService(guesser)

        assertThatThrownBy { useCase.guess(jpeg(0)) }.isInstanceOf(RoomAnalysisException.InvalidPhoto::class.java)
        assertThatThrownBy { useCase.guess(jpeg(GuessSpaceService.MAX_BYTES + 1)) }.isInstanceOf(RoomAnalysisException.InvalidPhoto::class.java)
        assertThatThrownBy { useCase.guess(PhotoUpload("a.gif", "image/gif", ByteArray(10))) }.isInstanceOf(RoomAnalysisException.InvalidPhoto::class.java)
        assertThat(guesser.calls).isZero()
    }
}
