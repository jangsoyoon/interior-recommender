package com.swacademy.interior.analysis.domain

import com.swacademy.interior.recommendation.domain.Audience
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/**
 * 내 공간: 회원이 결과 화면에서 [내 공간에 저장]한 분석 하나. 이름을 붙여 마이페이지에서 다시 보고 고친다.
 * 회원과 분석 한 쌍에 하나 (DB 유일 제약). 분석이 지워지면 함께 지워진다 (외래 키 cascade).
 * 공간 종류·쓰는 사람은 분석에도 적혀 있지만, 회원이 고친 값은 여기와 분석 양쪽에 같이 적는다
 * (분석 쪽 값은 추천이 쓰고, 여기 값은 목록 분류에 쓴다)
 */
@Entity
@Table(name = "my_space")
class MySpace private constructor(
    @Id
    @Column(name = "space_id")
    val id: String,

    @Column(name = "member_id", nullable = false)
    val memberId: String,

    @Column(name = "analysis_id", nullable = false)
    val analysisId: String,

    @Column(name = "saved_at", nullable = false)
    val savedAt: Instant,
) {
    @Column(name = "name", nullable = false)
    var name: String = ""
        protected set

    @Enumerated(EnumType.STRING)
    @Column(name = "space")
    var space: SpaceType? = null
        protected set

    @Enumerated(EnumType.STRING)
    @Column(name = "audience")
    var audience: Audience? = null
        protected set

    /** 이름을 바꾼다. 비우면 공간 종류 이름으로 ("침실") */
    fun rename(newName: String?) {
        name = nameOrDefault(newName, space)
    }

    /** 무슨 공간이고 누가 쓰는지 고친다 */
    fun describe(space: SpaceType?, audience: Audience?) {
        this.space = space
        this.audience = audience
    }

    fun belongsTo(memberId: String): Boolean = this.memberId == memberId

    /**
     * 같은 방인지: 공간 종류와 쓰는 사람(모르면 어른)이 둘 다 같으면 같은 방이다 (어른 침실과 아이 침실은 다른 방).
     * 공간 종류를 모르거나 "기타"면 겹쳐도 같은 방으로 보지 않는다.
     * 공간마다 사진 한 장을 기준으로 추천하므로, 같은 방이 둘이면 어느 사진으로 추천할지 애매해진다
     */
    fun isSameRoomAs(space: SpaceType?, audience: Audience?): Boolean =
        space != null && space != SpaceType.OTHER &&
            this.space == space && (this.audience ?: Audience.ADULT) == (audience ?: Audience.ADULT)

    override fun equals(other: Any?): Boolean = other is MySpace && other.id == id
    override fun hashCode(): Int = id.hashCode()

    companion object {
        const val MAX_NAME = 30

        fun save(memberId: String, analysis: RoomAnalysis, name: String?, at: Instant = Instant.now()): MySpace {
            require(memberId.isNotBlank()) { "회원 번호가 비어 있습니다" }
            return MySpace(UUID.randomUUID().toString(), memberId, analysis.id, at).also {
                it.describe(analysis.space, analysis.audience)
                it.rename(name)
            }
        }

        /** 이름이 비었으면 "우리 집 침실"처럼, 공간 종류도 모르면 "우리 집" */
        fun nameOrDefault(name: String?, space: SpaceType?): String {
            val trimmed = name?.trim().orEmpty()
            require(trimmed.length <= MAX_NAME) { "이름은 ${MAX_NAME}자까지 쓸 수 있습니다" }
            if (trimmed.isNotEmpty()) return trimmed
            return if (space == null || space == SpaceType.OTHER) "우리 집" else "우리 집 ${space.label}"
        }
    }
}
