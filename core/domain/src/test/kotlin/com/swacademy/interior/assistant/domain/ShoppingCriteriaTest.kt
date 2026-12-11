package com.swacademy.interior.assistant.domain

import com.swacademy.interior.recommendation.domain.Category
import com.swacademy.interior.recommendation.domain.Product
import com.swacademy.interior.recommendation.domain.ProductAttributes
import com.swacademy.interior.recommendation.domain.ProductId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ShoppingCriteriaTest {

    private fun sofa(id: String, name: String, vararg materials: String) =
        Product(ProductId(id), name, Category("Sofas"), ProductAttributes(materials = materials.toSet()), reviewCount = 1)

    @Test
    fun `피할 소재는 소재 태그와 상품 이름 두 갈래로 거른다`() {
        val criteria = ShoppingCriteria.of("고양이 키움", listOf("microfiber", "washable"), listOf("Faux Leather", "shag"))

        assertThat(criteria.avoidMaterials).containsExactly("Leather")
        assertThat(criteria.violation(sofa("A", "Modern Loveseat", "Leather"))).isEqualTo("소재 Leather")
        assertThat(criteria.violation(sofa("B", "Faux Leather Sofa Bed", "Wood"))).isEqualTo("이름에 faux leather")
        assertThat(criteria.violation(sofa("C", "Shaggy Rug"))).isNull() // 낱말 경계: shag ≠ shaggy
        assertThat(criteria.allows(sofa("D", "Microfiber Sofa", "Polyester"))).isTrue()
    }

    @Test
    fun `소재 이름이 통째일 때만 소재 전체를 피한다`() {
        val criteria = ShoppingCriteria.of("아이", emptyList(), listOf("glass", "sharp metal edges"))

        assertThat(criteria.avoidMaterials).containsExactly("Glass")
        assertThat(criteria.allows(sofa("A", "Metal Frame Bench", "Metal"))).isTrue()
    }

    @Test
    fun `이상한 낱말은 버리고 많아야 여섯 개만 받는다`() {
        val criteria = ShoppingCriteria.of(" ", listOf("ok", "가죽", "a very long phrase with many words", "x"), (1..9).map { "word$it".replace(Regex("\\d"), "") + "abcdefghi".take(it) })

        assertThat(criteria.prefer).containsExactly("ok")
        assertThat(criteria.avoidWords).hasSize(6)
    }

    @Test
    fun `대화 기록의 마지막 기준 표시를 다시 읽는다`() {
        val first = ShoppingCriteria.of("강아지", emptyList(), listOf("linen")).encode()
        val last = ShoppingCriteria.of("고양이 키움", listOf("microfiber"), listOf("leather", "loop")).encode()

        val restored = ShoppingCriteria.lastIn(listOf("소파 보여 줘\n[기준: $first]", "이런 소파는 어때요?\n[기준: $last]"))!!

        assertThat(restored.situation).isEqualTo("고양이 키움")
        assertThat(restored.prefer).containsExactly("microfiber")
        assertThat(restored.avoidMaterials).containsExactly("Leather")
        assertThat(restored.avoidWords).containsExactly("leather", "loop")
        assertThat(ShoppingCriteria.lastIn(listOf("기준 없는 대화"))).isNull()
        // 마지막 답에 기준이 없으면(고객이 × 로 뺐으면) 예전 답의 기준을 되살리지 않는다
        assertThat(ShoppingCriteria.lastIn(listOf("이런 소파는 어때요?\n[기준: $last]", "밝은 색 후보예요."))).isNull()
    }

    @Test
    fun `유지 여부와 묻던 질문도 표시로 들고 다니고, 같은 상황을 다시 세우면 유지를 이어받는다`() {
        val asking = ShoppingCriteria.of("고양이 키움", emptyList(), listOf("leather")).awaiting("더 저렴한 것")
        val restored = ShoppingCriteria.lastIn(listOf("물어봤어요\n[기준: ${asking.encode()}]"))!!

        assertThat(restored.pendingQuestion).isEqualTo("더 저렴한 것")
        assertThat(restored.kept).isFalse()
        val kept = restored.keep()
        assertThat(kept.pendingQuestion).isNull()
        assertThat(ShoppingCriteria.lastIn(listOf("[기준: ${kept.encode()}]"))!!.kept).isTrue()
        assertThat(ShoppingCriteria.of("고양이 키움", emptyList(), listOf("shag")).inheritFrom(kept).kept).isTrue()
        assertThat(ShoppingCriteria.of("아이", emptyList(), listOf("glass")).inheritFrom(kept).kept).isFalse()
    }

    @Test
    fun `고객 말에 그 상황이 다시 나왔는지 보고, 모델에게 보낼 글에서는 표시를 뺀다`() {
        val criteria = ShoppingCriteria.of("고양이 키움", emptyList(), listOf("leather"))

        assertThat(criteria.isMentionedIn("고양이 털 덜 붙는 다른 색")).isTrue()
        assertThat(criteria.isMentionedIn("비슷한데 더 저렴한 것")).isFalse()
        assertThat(ShoppingCriteria.strip("골랐어요\n[보여 준 상품: A]\n[기준: ${criteria.encode()}]")).isEqualTo("골랐어요\n[보여 준 상품: A]")
        assertThat(criteria.label()).isEqualTo("고양이 키움 기준")
        assertThat(ShoppingCriteria.clearedIn(listOf("골랐어요\n[기준 해제]"))).isTrue()
        assertThat(ShoppingCriteria.clearedIn(listOf("골랐어요\n[기준 해제]", "다음 답"))).isFalse()
        assertThat(ShoppingCriteria.strip("골랐어요\n[기준 해제]")).isEqualTo("골랐어요")
    }
}
