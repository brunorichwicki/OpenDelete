package com.opendelete.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** Etapa 0: garante que o pipeline de testes JVM executa. Removido na Etapa 1. */
class ToolchainTest {
    @Test
    fun pipelineDeTestesExecuta() {
        assertEquals(4, 2 + 2)
    }
}
