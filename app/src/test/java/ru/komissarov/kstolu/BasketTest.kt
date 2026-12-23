package ru.komissarov.kstolu

import org.junit.Assert.*
import org.junit.Test

class BasketTest {
    private val rolls=Dish(1,1,"Роллы","","",48900,4,listOf("Салфетки","Палочки","Имбирь","Соевый соус"))
    private val soup=Dish(2,2,"Суп","","",21900,11,listOf("Салфетки","Ложка"))
    @Test fun kitsPerServing(){
        val b=Basket(listOf(Line(rolls,2),Line(soup,1)))
        assertEquals(119700L,b.total)
        assertEquals(mapOf("Салфетки" to 3,"Палочки" to 2,"Имбирь" to 2,"Соевый соус" to 2,"Ложка" to 1),b.extras)
    }
    @Test fun bonusCapRoundsDown(){
        val b=Basket(listOf(Line(rolls,1)))
        assertEquals(146,b.limit(500))
        assertEquals(12,b.limit(12))
        assertEquals(0,Basket(emptyList()).limit(100))
    }
    @Test fun limitChangesAtFirstWholeBonus(){
        // 30% of 3.33 ₽ is below one bonus. At 3.34 ₽ it crosses the boundary.
        val below = Basket(listOf(Line(rolls.copy(price = 333), 1)))
        val above = Basket(listOf(Line(rolls.copy(price = 334), 1)))
        assertEquals(0, below.limit(100))
        assertEquals(1, above.limit(100))
        assertEquals(0, above.limit(0))
    }
    @Test fun closedOrdersGoToHistory(){
        for (status in listOf("ACCEPTED", "PREPARING", "ON_THE_WAY")) assertFalse(isClosedOrder(status))
        for (status in listOf("DELIVERED", "CANCELLED")) assertTrue(isClosedOrder(status))
    }
    @Test fun phones(){
        assertTrue(validPhone("+7 (900) 000-00-00"))
        assertTrue(validPhone("89000000000"))
        assertFalse(validPhone("+700"))
        assertFalse(validPhone("abc9000000000"))
    }
}
