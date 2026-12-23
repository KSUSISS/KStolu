package ru.komissarov.kstolu

import android.app.Application
import android.content.Context
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import org.json.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

fun JSONArray.rows()=List(length()){ getJSONObject(it) }
fun JSONObject.rows(key:String)=getJSONArray(key).rows()
fun JSONObject.extras()=getJSONArray("extras").let { a -> List(a.length()){a.getString(it)} }
fun json(vararg fields:Pair<String,Any>)=JSONObject(mapOf(*fields))
enum class Page { MENU, CART, AUTH, CHECKOUT, PROFILE, ORDERS, ADMIN }
internal const val API_URL = "http://10.0.2.2:8787/"
private class ApiError(val code:Int, message:String):Exception(message)

/** Управляет сессией, локальной корзиной и экранами во время смены конфигурации. */
class Cafe(app:Application):AndroidViewModel(app) {
    private val prefs=app.getSharedPreferences("cafe",Context.MODE_PRIVATE)
    private var token=prefs.getString("token","").orEmpty()
    private var data by mutableStateOf(JSONObject(app.assets.open("menu.json").bufferedReader().use{it.readText()}))
    val groups get()=data.rows("categories").map{Group(it.getInt("id"),it.optInt("parent_id"),it.getString("name"),it.getBoolean("active"))}
    val dishes get()=data.rows("dishes").map{
        Dish(it.getInt("id"),it.getInt("category_id"),it.getString("name"),it.getString("description"),
            it.getString("portion"),it.getInt("price_minor"),it.getInt("photo"),it.extras(),it.getBoolean("available"),
            if(it.isNull("photo_key")) null else it.getString("photo_key"))
    }
    val orders get()=data.rows("orders")
    val user get()=data.optJSONObject("user")
    val admin get()=user?.optString("role")=="ADMIN"
    val balance get()=user?.optInt("bonus")?:0
    var page by mutableStateOf(Page.MENU)
    var category by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
    var offline by mutableStateOf(false)
    var error by mutableStateOf("")
    var address by mutableStateOf("")
    var spend by mutableStateOf(false)
    var afterAuth=Page.PROFILE
    var selected by mutableStateOf<Dish?>(null)
    var receipt by mutableIntStateOf(0)
    private val cart=mutableStateMapOf<Int,Line>()
    val basket get()=Basket(cart.values.sortedBy{it.dish.id})
    private var lastPayload=""
    private var requestKey=""
    init { refresh() }

    fun qty(d:Dish)=cart[d.id]?.qty?:0
    fun change(d:Dish,delta:Int){
        val q=(qty(d)+delta).coerceIn(0,99)
        if(q==0) cart.remove(d.id) else cart[d.id]=Line(d,q)
    }
    fun navigate(p:Page) {
        error=""
        selected=null
        receipt=0
        if(p in listOf(Page.ORDERS,Page.PROFILE,Page.CHECKOUT)&&user==null){
            afterAuth=p
            page=Page.AUTH
        } else {
            page=p
            if(p==Page.CHECKOUT && address.isBlank()) address=user?.optString("address").orEmpty()
            if(p in listOf(Page.MENU,Page.ORDERS,Page.PROFILE,Page.ADMIN)) refresh()
        }
    }

    private fun post(path:String,body:JSONObject,sessionToken:String):JSONObject {
        val conn=URL(API_URL+path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod="POST"
            conn.connectTimeout=4000
            conn.readTimeout=8000
            conn.setRequestProperty("Content-Type","application/json")
            if(sessionToken.isNotEmpty()) conn.setRequestProperty("Authorization","Bearer "+sessionToken)
            conn.doOutput=true
            conn.outputStream.use{it.write(body.toString().toByteArray())}
            val status=conn.responseCode
            val stream=if(status==200) conn.inputStream else conn.errorStream
            val result=JSONObject(stream.bufferedReader().use{it.readText()})
            if(status!=200) throw ApiError(status,result.optString("error"))
            return result
        } finally {conn.disconnect()}
    }

    fun refresh()=send("state")

    suspend fun refreshOpenOrders() {
        if (busy || page != Page.ORDERS || token.isEmpty()) return
        val previous = data
        val sessionToken = token
        val result = try {
            withContext(Dispatchers.IO) { post("state", JSONObject(), sessionToken) }
        } catch (_: java.io.IOException) {
            return
        } catch (_: ApiError) {
            return
        } catch (_: JSONException) {
            return
        }
        if (page == Page.ORDERS && !busy && data === previous && token == sessionToken &&
            result.optJSONObject("user") != null) {
            updateData(result)
            offline = false
        }
    }

    private fun updateData(result: JSONObject) {
        data = result
        if (cart.isEmpty()) return
        for (dish in dishes) {
            val line = cart[dish.id] ?: continue
            val updated = line.dish.copy(photo = dish.photo, photoKey = dish.photoKey)
            if (updated != line.dish) cart[dish.id] = line.copy(dish = updated)
        }
    }

    fun send(path:String,body:JSONObject=JSONObject(),done:(JSONObject)->Unit={}){
        if(busy) return
        busy=true
        error=""
        val sessionToken = token
        viewModelScope.launch {
            try {
                val result=withContext(Dispatchers.IO){post(path,body,sessionToken)}
                offline=false
                updateData(result)
                token=if(user==null) "" else result.optString("token",token)
                prefs.edit().putString("token",token).apply()
                if(path=="logout"){cart.clear(); address=""; spend=false}
                if(path=="profile") address=user?.optString("address").orEmpty()
                if(user==null && page in listOf(Page.CHECKOUT,Page.ORDERS,Page.PROFILE,Page.ADMIN)) navigate(Page.PROFILE)
                if(groups.none{it.id==category}) category=0
                done(result)
            } catch(e:ApiError){
                error=e.message.orEmpty()
                if(e.code==401 && path!="login"){
                    token=""
                    prefs.edit().remove("token").apply()
                    data.remove("user")
                    afterAuth=if(page==Page.CHECKOUT) Page.CHECKOUT else Page.PROFILE
                    page=Page.AUTH
                }
                if(e.code==409 && path=="order"){
                    page=Page.CART
                    runCatching { updateData(withContext(Dispatchers.IO){post("state",JSONObject(),sessionToken)}) }
                }
            } catch(e:java.io.IOException){
                android.util.Log.w("KStolu","Ошибка подключения",e)
                offline=true
                if(path!="state") error="Нет связи с кафе. Повторите попытку."
            } catch(e:JSONException){ error="Сервер вернул неполные данные" }
            finally { busy=false }
        }
    }
    fun outdated()=basket.lines.any{line->dishes.none{it.available&&it==line.dish}}
    fun reprice() {
        basket.lines.forEach { line ->
            val current=dishes.find{it.id==line.dish.id && it.available}
            if(current==null) cart.remove(line.dish.id) else cart[current.id]=line.copy(dish=current)
        }
        error=""
    }

    /** Повтор после сетевой ошибки использует тот же ключ до изменения состава заказа. */
    fun buy(){
        val b=basket
        val items=JSONArray()
        b.lines.forEach{items.put(json("id" to it.dish.id,"qty" to it.qty,"price" to it.dish.price))}
        val payload=json("items" to items,"address" to address.trim(),"spend" to if(spend)b.limit(balance) else 0)
        if(lastPayload!=payload.toString()){
            lastPayload=payload.toString()
            requestKey=UUID.randomUUID().toString()
        }
        send("order",payload.put("key",requestKey)){
            cart.clear()
            lastPayload=""
            spend=false
            page=Page.ORDERS
            receipt=it.getInt("orderId")
        }
    }
}
