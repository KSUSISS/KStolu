package ru.komissarov.kstolu

/** Цена одной порции хранится в копейках, комплектация задаётся на одну порцию. */
data class Dish(val id:Int, val category:Int, val name:String, val description:String,
                val portion:String, val price:Int, val photo:Int, val extras:List<String>, val available:Boolean=true,
                val photoKey:String?=null)
data class Group(val id:Int,val parent:Int,val name:String,val active:Boolean)
data class Line(val dish:Dish,val qty:Int)

/** Расчёт предварительного чека. Сервер повторно проверяет цены и остаток бонусов. */
class Basket(val lines:List<Line>) {
    val total = lines.sumOf { it.dish.price.toLong()*it.qty }
    val count = lines.sumOf { it.qty }
    fun limit(balance:Int) = minOf(balance,(total*3/1000).toInt())
    val extras = buildMap<String,Int> {
        lines.forEach { line -> line.dish.extras.forEach { put(it,(get(it) ?: 0)+line.qty) } }
    }
}
fun money(n:Number):String {
    val k=n.toLong()
    return (k/100).toString() + (if(k%100==0L) "" else ","+(k%100).toString().padStart(2,'0'))+" ₽"
}
fun validPhone(raw:String) = raw.replace(Regex("""[\s()+-]"""),"").matches(Regex("""[78]?\d{10}"""))
val statuses=mapOf("ACCEPTED" to "Принят","PREPARING" to "Готовится","ON_THE_WAY" to "В пути","DELIVERED" to "Доставлен","CANCELLED" to "Отменён")

fun isClosedOrder(status: String) = status == "DELIVERED" || status == "CANCELLED"
