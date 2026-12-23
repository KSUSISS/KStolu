package ru.komissarov.kstolu

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import org.json.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable fun Auth(m:Cafe)=Sheet {
    var register by rememberSaveable{mutableStateOf(true)}
    var name by rememberSaveable{mutableStateOf("")}
    var phone by rememberSaveable{mutableStateOf("")}
    var password by remember{mutableStateOf("")}
    Head(if(register)"Регистрация" else "Вход")
    if(m.afterAuth==Page.CHECKOUT) Note("Войдите, чтобы оформить заказ. Блюда останутся в корзине.")
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Chip("Новый аккаунт",register){register=true;m.error=""}
        Chip("Уже есть",!register){register=false;m.error=""}
    }
    if(register) Field(name,"Имя"){name=it.take(60)}
    Field(phone,"Телефон +7",KeyboardType.Phone){phone=it.take(25)}
    Field(password,"Пароль от 6 символов",KeyboardType.Password){password=it.take(128)}
    if(phone.length>=10&&!validPhone(phone)) Note("Введите 10 цифр или номер с +7 или 8.")
    Action(if(register)"Зарегистрироваться" else "Войти",!m.busy&&validPhone(phone)&&password.length>=6&&(!register||name.isNotBlank())){
        m.send(if(register)"register" else "login",json("phone" to phone,"name" to name,"password" to password)){m.navigate(m.afterAuth)}
    }
}

@Composable fun Profile(m:Cafe){
    val u=m.user?:return
    Sheet{
        var name by rememberSaveable{mutableStateOf(u.getString("name"))}
        var phone by rememberSaveable{mutableStateOf(u.getString("phone"))}
        var address by rememberSaveable{mutableStateOf(u.getString("address"))}
        Head("Мой профиль")
        Column(Modifier.fillMaxWidth().background(Green,Round).padding(20.dp)){
            Text("Бонусный баланс",color=Color.White)
            Text(m.balance.toString()+" Б",color=Color.White,fontWeight=FontWeight.Bold,fontSize=32.sp)
            Text("1 бонус = 1 ₽. Вернём 5% после доставки. Бонусами можно оплатить до 30% заказа.",color=Color.White)
        }
        if(m.admin) Action("Управление меню"){m.navigate(Page.ADMIN)}
        Field(name,"Имя"){name=it.take(60)}
        Field(phone,"Телефон",KeyboardType.Phone){phone=it.take(25)}
        Field(address,"Адрес по умолчанию"){address=it.take(500)}
        val changed=name!=u.getString("name")||phone!=u.getString("phone")||address!=u.getString("address")
        Action(if(changed)"Сохранить" else "Данные сохранены",changed&&name.isNotBlank()&&validPhone(phone)&&!m.busy){
            m.send("profile",json("name" to name,"phone" to phone,"address" to address))
        }
        TextButton({m.send("logout"){m.navigate(Page.MENU)}},enabled=!m.busy){Text("Выйти из аккаунта")}
    }
}
@Composable fun PairRow(label:String,value:String){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Text(label,Modifier.weight(1f))
        Text(value,fontWeight=FontWeight.SemiBold)
    }
}
@Composable fun Pack(b:Basket){
    Column(Modifier.fillMaxWidth().background(Color(0xFFF0F4EC),Round).padding(16.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
        Head("Бесплатно к заказу",size=17)
        b.extras.forEach{(title,n)->PairRow(title,"× "+n)}
    }
}
@Composable fun Cart(m:Cafe)=Sheet{
    Head("Корзина")
    val b=m.basket
    if(b.count==0){
        Note("Здесь появятся выбранные блюда.")
        Action("Посмотреть меню"){m.navigate(Page.MENU)}
    }else{
        b.lines.forEach{(d,q)->
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                DishPhoto(d,Modifier.size(86.dp))
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    Head(d.name,size=17)
                    Note(d.portion+" · "+money(d.price)+" за порцию")
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Stepper(m,d,Modifier.width(116.dp))
                        Text(money(d.price.toLong()*q),fontWeight=FontWeight.Bold)
                    }
                }
            }
        }
        Pack(b)
        if(m.outdated()){
            Note("Цены или состав меню изменились. Недоступные блюда будут удалены из корзины.")
            Action("Обновить корзину"){m.reprice()}
        }else Action("Оформить заказ · "+money(b.total),!m.busy){m.navigate(Page.CHECKOUT)}
    }
}
@Composable fun Checkout(m:Cafe)=Sheet{
    val b=m.basket
    Head("Оформление")
    Note("Доставка · "+m.user?.optString("name")+" · "+m.user?.optString("phone"))
    Field(m.address,"Улица, дом, квартира"){m.address=it.take(500)}
    Note("Сохраним этот адрес для следующего заказа.")
    b.lines.forEach{(d,q)->PairRow(d.name+" × "+q,money(q.toLong()*d.price))}
    PairRow("Доставка","Бесплатно")
    val limit=b.limit(m.balance)
    val total=b.total-if(m.spend)limit*100 else 0
    if(limit>0) Row(verticalAlignment=Alignment.CenterVertically){
        Text("Списать "+limit+" бонусов",Modifier.weight(1f))
        Switch(m.spend,{m.spend=it})
    }
    HorizontalDivider()
    PairRow("К оплате",money(total))
    Note("После доставки начислим "+(total/2000)+" Б")
    Text("Учебная оплата. Деньги с карты не списываются.",color=Orange)
    Action("Оплатить сейчас · "+money(total),m.address.trim().length>=5&&!m.busy&&b.count>0){m.buy()}
}

private fun date(s:String)=Instant.parse(s).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM.yyyy · HH:mm"))
@Composable fun Orders(m:Cafe){
    val (history, active) = m.orders.partition { isClosedOrder(it.getString("status")) }
    var showingHistory by rememberSaveable { mutableStateOf(false) }
    var notice by rememberSaveable { mutableStateOf("") }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, m) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(8_000)
                m.refreshOpenOrders()
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Head(if (m.admin) "Все заказы" else "Мои заказы", Modifier.weight(1f))
            TextButton({m.refresh()}, enabled = !m.busy) { Text("Обновить") }
        }
        PrimaryTabRow(selectedTabIndex = if (showingHistory) 1 else 0) {
            Tab(!showingHistory, { showingHistory = false; notice = "" }, text = { Text("Активные (${active.size})") })
            Tab(showingHistory, { showingHistory = true; notice = "" }, text = { Text("История") })
        }
        val list = if (showingHistory) history else active
        key(showingHistory) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (notice.isNotEmpty()) item { Note(notice) }
                if (!showingHistory && active.any { it.getInt("id") == m.receipt && it.getString("status") == "ACCEPTED" }) {
                    item { Head("Заказ №${m.receipt} принят", size = 19) }
                }
                if (list.isEmpty()) item {
                    Note(if (showingHistory) "Здесь появятся доставленные и отменённые заказы." else "Активных заказов нет.")
                }
                items(list, key = { it.getInt("id") }) { order ->
                    OrderCard(m, order) { id, status ->
                        notice = if (status == "DELIVERED") "Заказ №$id закрыт и перенесён в историю."
                                 else "Заказ №$id отменён и перенесён в историю."
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderCard(m: Cafe, order: JSONObject, onClosed: (Int, String) -> Unit) {
    val id = order.getInt("id")
    val status = order.getString("status")
    var expanded by rememberSaveable { mutableStateOf(m.receipt == id) }
    Column(Modifier.fillMaxWidth().background(Cream, Round).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Head("№$id  ·  ${statuses.getValue(status)}", size = 19)
        Note(date(order.getString("created_at")))
        PairRow(if (status == "CANCELLED") "Возврат · демо" else "Оплачено · демо", money(order.getLong("total_minor")))
        if (expanded) {
            Text(order.getString("recipient") + " · " + order.getString("phone"))
            Text(order.getString("address"))
            for (item in order.rows("items")) {
                val quantity = item.getInt("quantity")
                PairRow(item.getString("name") + " × " + quantity, money(quantity * item.getLong("price_minor")))
                Note(item.getString("portion") + " · " + item.extras().joinToString())
            }
            if (status != "CANCELLED") {
                val bonusText = if (status == "DELIVERED") "Начислено " else "После доставки +"
                Note("Списано ${order.getInt("spent")} Б · $bonusText${order.getInt("earned")} Б")
            }
            HorizontalDivider()
            for (event in order.rows("history")) {
                Note(date(event.getString("changed_at")) + "  " + statuses[event.getString("status")])
            }
        }
        TextButton({ expanded = !expanded }) { Text(if (expanded) "Свернуть" else "Состав и история") }
        if (m.admin && !isClosedOrder(status)) {
            OrderActions(m, id, status, onClosed)
        }
    }
}

@Composable
private fun OrderActions(m: Cafe, id: Int, status: String, onClosed: (Int, String) -> Unit) {
    var pending by rememberSaveable(status) { mutableStateOf<String?>(null) }
    fun advance(next: String) = m.send("status", json("id" to id, "status" to next)) {
        if (isClosedOrder(next)) onClosed(id, next)
    }
    when (status) {
        "ACCEPTED" -> Action("Начать готовить", !m.busy) { advance("PREPARING") }
        "PREPARING" -> Action("Передать в доставку", !m.busy) { advance("ON_THE_WAY") }
        "ON_THE_WAY" -> Action("Закрыть заказ", !m.busy) { pending = "DELIVERED" }
    }
    if (status == "ACCEPTED" || status == "PREPARING") {
        TextButton(onClick = { pending = "CANCELLED" }, enabled = !m.busy) { Text("Отменить заказ") }
    }
    pending?.let { next ->
        val delivered = next == "DELIVERED"
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(if (delivered) "Закрыть заказ №$id?" else "Отменить заказ №$id?") },
            text = { Text(if (delivered) "Подтвердите, что покупатель получил заказ." else "Заказ перейдёт в историю со статусом «Отменён».") },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    advance(next)
                }, enabled = !m.busy) {
                    Text(if (delivered) "Подтвердить доставку" else "Отменить заказ")
                }
            },
            dismissButton = { TextButton({ pending = null }) { Text("Назад") } }
        )
    }
}
