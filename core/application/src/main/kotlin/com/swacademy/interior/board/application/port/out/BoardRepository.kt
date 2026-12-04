package com.swacademy.interior.board.application.port.out

import com.swacademy.interior.board.domain.Board
import org.springframework.data.repository.Repository

/** 보드 저장소. Spring Data JPA가 직접 구현한다 (메서드 이름으로 쿼리) */
interface BoardRepository : Repository<Board, String> {
    fun save(board: Board): Board

    fun findById(id: String): Board?

    fun findByOwnerIdOrderByCreatedAtDesc(ownerId: String): List<Board>

    fun delete(board: Board)
}
