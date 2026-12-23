package ru.komissarov.kstolu

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import org.junit.Rule
import org.junit.Test
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.random.Random

class PurchaseTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private fun text(s:String)=ui.onNodeWithText(s,substring=true)
    private fun waitFor(s:String)=ui.waitUntil(20000){ui.onAllNodesWithText(s,substring=true).fetchSemanticsNodes().isNotEmpty()}

    private fun availableDish(): JSONObject {
        val connection = URL("http://10.0.2.2:8787/state").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.outputStream.use { it.write("{}".toByteArray()) }
            val menu = connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            return checkNotNull(menu.getJSONArray("dishes").optJSONObject(0)) {
                "Для проверки заказа в тестовой базе требуется хотя бы одно доступное блюдо"
            }
        } finally {
            connection.disconnect()
        }
    }

    @Test fun guestRegistersAndPlacesOrder() {
        val dish = availableDish()
        val name = dish.getString("name")
        val address = "Test Street ${Random.nextInt(10, 100)}"
        val phone = "7000" + Random.nextInt(1_000_000, 10_000_000)
        val password = UUID.randomUUID().toString().take(12)
        waitFor(name)
        ui.onNodeWithText(name).performClick()
        val addButton = text("Добавить за")
        val addLabel = addButton.fetchSemanticsNode().config[SemanticsProperties.Text].first().text
        val expectedPrice = addLabel.removePrefix("Добавить за ")
        addButton.performScrollTo().performClick()
        text("Корзина").performClick()
        text("Бесплатно к заказу").assertExists()
        val extras = dish.getJSONArray("extras")
        for (i in 0 until extras.length()) text(extras.getString(i)).assertExists()
        text("Оформить заказ").performScrollTo().performClick()
        text("Регистрация").assertExists()
        ui.onNode(hasSetTextAction() and hasText("Имя")).performTextInput("UI Test")
        ui.onNode(hasSetTextAction() and hasText("Телефон +7")).performTextInput(phone)
        ui.onNode(hasSetTextAction() and hasText("Пароль от 6 символов")).performTextInput(password)
        text("Зарегистрироваться").performScrollTo().performClick()
        waitFor("Оформление")
        text("Оплатить сейчас").assertIsNotEnabled()
        ui.onNode(hasSetTextAction() and hasText("Улица, дом, квартира")).performTextInput(address)
        text("Оплатить сейчас · $expectedPrice").assertIsEnabled()
        text("Оплатить сейчас").performScrollTo().performClick()
        waitFor("Заказ №")
        text("Оплачено").assertExists()
        text(address).assertExists()
        text("Корзина").performClick()
        text("Здесь появятся").assertExists()
        text("Профиль").performClick()
        waitFor("Выйти из аккаунта")
        text("Выйти из аккаунта").performScrollTo().performClick()
        waitFor("Бонусы за заказы")
    }
}
