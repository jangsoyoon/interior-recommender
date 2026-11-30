package com.swacademy.interior

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication(scanBasePackages = ["com.swacademy.interior"])
class InteriorApplication

fun main(args: Array<String>) {
    runApplication<InteriorApplication>(*args)
}
