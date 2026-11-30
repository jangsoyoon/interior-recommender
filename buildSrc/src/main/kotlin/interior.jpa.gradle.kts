// JPA 엔티티가 있는 모듈: Kotlin 클래스를 JPA가 다룰 수 있게 open + 기본 생성자 생성
plugins {
    id("org.jetbrains.kotlin.plugin.jpa")
    id("org.jetbrains.kotlin.plugin.allopen")
}

allOpen {
    annotation("jakarta.persistence.Entity")
    annotation("jakarta.persistence.Embeddable")
    annotation("jakarta.persistence.MappedSuperclass")
}
