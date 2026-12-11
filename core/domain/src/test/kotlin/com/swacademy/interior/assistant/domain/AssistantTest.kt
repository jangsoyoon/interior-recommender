package com.swacademy.interior.assistant.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class AssistantTest {

    @Test
    fun `답의 상품 표시는 받은 상품만 순서대로 고르고 글에서 지운다`() {
        val m = ProductMentions.extract("원목 협탁 [[B01]] 이 좋아요. 러그는 [[FAKE]] [[B02]], 다시 [[B01]].", setOf("B01", "B02"))

        assertThat(m.productIds).containsExactly("B01", "B02")
        assertThat(m.text).isEqualTo("원목 협탁 이 좋아요. 러그는, 다시.")
    }

    @Test
    fun `상품 줄은 카드의 한 줄 이유가 되고 요약 글에서 빠진다`() {
        val m = ProductMentions.extract(
            "원목 협탁 세 개를 골랐어요.\n[[B01]] 월넛 브라운, 서랍 수납 · 58,400원\n- [[B02]]: 체리색 오픈 선반\n또 어떤 걸 찾아 드릴까요?",
            setOf("B01", "B02"),
        )

        assertThat(m.text).isEqualTo("원목 협탁 세 개를 골랐어요.\n또 어떤 걸 찾아 드릴까요?")
        assertThat(m.productIds).containsExactly("B01", "B02")
        assertThat(m.notes).containsEntry("B01", "월넛 브라운, 서랍 수납 · 58,400원").containsEntry("B02", "체리색 오픈 선반")
    }

    @Test
    fun `대화는 최근 것만, 도우미 말로 시작하지 않게 자른다`() {
        val history = (1..20).map { ChatMessage(if (it % 2 == 0) ChatRole.USER else ChatRole.ASSISTANT, "m$it") }

        val trimmed = AssistantPolicy.trim(history)

        assertThat(trimmed.first().role).isEqualTo(ChatRole.USER)
        assertThat(trimmed.size).isLessThanOrEqualTo(AssistantPolicy.MAX_HISTORY)
    }

    @Test
    fun `빈 메시지와 너무 긴 메시지는 받지 않는다`() {
        assertThatThrownBy { ChatMessage(ChatRole.USER, "  ") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { ChatMessage(ChatRole.USER, "가".repeat(1_001)) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `추천 설명은 이유·장점·아쉬운 점·순위 까닭을 한 줄로 담고, 빈 값과 구분 기호는 걸러진다`() {
        val note = PickNote("월넛 톤 ¦ 서랍", pros = listOf("수납 넉넉", " ", "a", "b", "c", "d"), con = "", rankWhy = "가장 잘 맞아요", tags = listOf("원목", "원목", " "))

        assertThat(note.encode()).isEqualTo("월넛 톤 서랍 ¦ +수납 넉넉 ¦ +a ¦ +b ¦ +c ¦ #가장 잘 맞아요 ¦ @원목")
        assertThat(PickNote(" ").isEmpty()).isTrue()
    }
}
