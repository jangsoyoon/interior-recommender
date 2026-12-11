package com.swacademy.interior.board.application.port.out

import com.swacademy.interior.board.domain.Board
import com.swacademy.interior.board.domain.Visibility
import org.springframework.data.domain.Limit
import org.springframework.data.repository.Repository

/** 보드 저장소. Spring Data JPA가 직접 구현한다 (메서드 이름으로 쿼리) */
interface BoardRepository : Repository<Board, String> {
    fun save(board: Board): Board

    fun findById(id: String): Board?

    fun findByOwnerIdOrderByCreatedAtDesc(ownerId: String): List<Board>

    /** 다른 집 구경 후보: 공개 보드를 최근에 만든 순으로 limit 개까지 */
    fun findByVisibilityOrderByCreatedAtDesc(visibility: Visibility, limit: Limit): List<Board>

    /** 팔로우 피드: 팔로우한 회원들의 공개 보드를 최근에 만든 순으로 limit 개까지 */
    fun findByOwnerIdInAndVisibilityOrderByCreatedAtDesc(ownerIds: Collection<String>, visibility: Visibility, limit: Limit): List<Board>

    /** 집 구경: 사진을 하나라도 집 구경에 올린 보드를 최근에 만든 순으로 limit 개까지 (shared = true) */
    fun findDistinctByPhotosSharedOrderByCreatedAtDesc(shared: Boolean, limit: Limit): List<Board>

    fun delete(board: Board)

    /** 이 사진들 중 하나라도 붙어 있는 보드 (저장 수 세기) */
    fun findByPhotosAnalysisIdIn(analysisIds: Collection<String>): List<Board>

    /** 이 분석(사진)이 어떤 보드에든 붙어 있는지 */
    fun existsByPhotosAnalysisId(analysisId: String): Boolean
}
