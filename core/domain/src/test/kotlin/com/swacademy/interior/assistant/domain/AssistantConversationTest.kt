package com.swacademy.interior.assistant.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class AssistantConversationTest {

    @Test
    fun `제목은 첫 질문, 답의 상품·선택지·이유는 다시 꺼낼 수 있다`() {
        val c = AssistantConversation.start("m1", "「원목 협탁」 이 상품 어때요? (B0ABC)")
        c.record(ConversationTurn.question("원목 협탁"), ConversationTurn.answer("골랐어요", listOf("B1", "B2"), listOf("더 저렴한 것"), mapOf("B1" to "서랍\n수납")))

        assertThat(c.title).isEqualTo("「원목 협탁」 이 상품 어때요?")
        val answer = c.turns().last()
        assertThat(answer.productIdList()).containsExactly("B1", "B2")
        assertThat(answer.choiceList()).containsExactly("더 저렴한 것")
        assertThat(answer.noteMap()).containsEntry("B1", "서랍 수납")
    }

    @Test
    fun `오래된 턴은 버리고, 답 없이 질문만 남길 수 없다`() {
        val c = AssistantConversation.start("m1", "q")
        repeat(40) { c.record(ConversationTurn.question("q$it"), ConversationTurn.answer("a$it", emptyList(), emptyList(), emptyMap())) }

        assertThat(c.turns()).hasSize(AssistantConversation.MAX_TURNS)
        assertThat(c.turns().first().text).isEqualTo("q10")
        assertThatThrownBy { c.record(ConversationTurn.question("q"), ConversationTurn.question("q")) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
