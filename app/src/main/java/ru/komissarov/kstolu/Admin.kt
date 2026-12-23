package ru.komissarov.kstolu

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.CancellationException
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

@Composable fun Admin(m:Cafe){
    if(!m.admin)return
    var editing by rememberSaveable{mutableStateOf("")}
    var index by rememberSaveable{mutableIntStateOf(0)}
    fun edit(type:String,id:Int=0){index=id;editing=type}
    key(editing,index){
        Sheet{
            if(editing==""){
                Head("Управление меню")
                Action("Добавить категорию"){edit("group")}
                for(g in m.groups) TextButton({edit("group",g.id)}){Text((if(g.parent!=0)"↳ " else "")+g.name+if(g.active)"" else " · скрыто")}
                if (m.groups.isEmpty()) Note("Сначала добавьте категорию для блюд.")
                Action("Добавить блюдо",m.groups.isNotEmpty()){edit("dish")}
                for(d in m.dishes) TextButton({edit("dish",d.id)}){Text(d.name+" · "+money(d.price)+if(d.available)"" else " · скрыто")}
            }else{
                val dish=m.dishes.find{it.id==index}
                val group=m.groups.find{it.id==index}
                val food=editing=="dish"
                var name by rememberSaveable{mutableStateOf(if(food)dish?.name.orEmpty() else group?.name.orEmpty())}
                var active by rememberSaveable{mutableStateOf(if(food)dish?.available?:true else group?.active?:true)}
                var parent by rememberSaveable{mutableIntStateOf(if(food)dish?.category?:m.groups.firstOrNull()?.id?:0 else group?.parent?:0)}
                var desc by rememberSaveable{mutableStateOf(dish?.description.orEmpty())}
                var portion by rememberSaveable{mutableStateOf(dish?.portion.orEmpty())}
                var photo by rememberSaveable{mutableIntStateOf(dish?.photo?:0)}
                var price by rememberSaveable{mutableStateOf(dish?.price?.let{money(it).removeSuffix(" ₽")}.orEmpty())}
                var extras by rememberSaveable{mutableStateOf(dish?.extras?.joinToString()?:"Салфетки")}
                var uri by rememberSaveable { mutableStateOf<Uri?>(null) }
                var useBuiltIn by rememberSaveable { mutableStateOf(dish?.photoKey == null) }
                var upload by remember(uri) { mutableStateOf<PreparedPhoto?>(null) }
                val preparing = uri != null && upload == null
                val minor=price.replace(',','.').toBigDecimalOrNull()?.let{runCatching{it.movePointRight(2).intValueExact()}.getOrNull()}?:0
                Head(if(food)"Блюдо" else "Категория")
                Field(name,"Название"){name=it.take(if(food)60 else 40)}
                if(food||index==0){
                    Note(if(food)"Категория" else "Родительский раздел")
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        if(!food)Chip("Нет",parent==0){parent=0}
                        m.groups.filter{food||it.parent==0}.forEach{Chip(it.name,parent==it.id){parent=it.id}}
                    }
                }
                if(food){
                    Field(desc,"Состав"){desc=it.take(500)}
                    Field(portion,"Порция"){portion=it.take(50)}
                    Field(price,"Цена в рублях",KeyboardType.Decimal){if(it.matches(Regex("[0-9]{0,6}([.,][0-9]{0,2})?")))price=it}
                    Field(extras,"В комплекте, через запятую"){extras=it}
                    val resolver = LocalContext.current.contentResolver
                    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { chosen ->
                        if (chosen != null) {
                            uri = chosen
                            m.error = ""
                        }
                    }
                    LaunchedEffect(uri) {
                        val selected = uri ?: return@LaunchedEffect
                        try {
                            upload = preparePhoto(resolver, selected)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            uri = null
                            m.error = "Не удалось открыть фото. Выберите другое изображение."
                        }
                    }
                    Head("Фотография блюда", size=18)
                    Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                        val frame = Modifier.size(104.dp).clip(Round)
                        val prepared = upload
                        when {
                            preparing -> Box(frame.background(Cream), contentAlignment=Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(28.dp))
                            }
                            prepared != null -> Image(prepared.preview.asImageBitmap(), "Новое фото", frame, contentScale=ContentScale.Crop)
                            !useBuiltIn && dish != null -> DishPhoto(dish,frame)
                            else -> Photo(photo,frame)
                        }
                        Column(Modifier.weight(1f)) {
                            OutlinedButton(onClick={
                                picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                            }, enabled=!preparing && !m.busy, shape=Round) { Text("Загрузить фото") }
                            if (uri != null) TextButton(onClick={ uri=null }, enabled=!m.busy) { Text("Отменить выбор") }
                        }
                    }
                    Note("Встроенные фотографии")
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        for(i in 0..16) {
                            val selected = uri == null && useBuiltIn && photo == i
                            Photo(i,Modifier.size(80.dp).border(3.dp,if(selected) Green else Color.Transparent,Round)
                                .clickable(enabled=!m.busy){ photo=i; useBuiltIn=true; uri=null })
                        }
                    }
                }
                Row(verticalAlignment=Alignment.CenterVertically){Text("Показывать в меню",Modifier.weight(1f));Switch(active,{active=it})}
                Action("Сохранить",!m.busy&&!preparing&&name.isNotBlank()&&(!food||parent>0&&minor in 1..10000000&&portion.isNotBlank()&&desc.isNotBlank())){
                    val body=json("id" to index,"name" to name,"active" to active,"parent" to parent)
                    if(food){
                        body.put("category",parent).put("price",minor).put("description",desc).put("portion",portion)
                            .put("available",active).put("photo",photo).put("extras",JSONArray(extras.split(',').map{it.trim()}.filter{it.isNotBlank()}))
                        if (upload != null) body.put("image",upload?.base64)
                        else if (useBuiltIn && dish?.photoKey != null) body.put("image",JSONObject.NULL)
                    }
                    m.send(if(food)"dish" else "category",body){editing=""}
                }
                if (index != 0) {
                    val savedName = if (food) dish?.name else group?.name
                    if (savedName != null) {
                        DeleteMenuItem(m, index, savedName, food) { editing = "" }
                    }
                }
                TextButton({editing=""},enabled=!m.busy){Text("Назад к списку")}
            }
        }
    }
}

@Composable
private fun DeleteMenuItem(m: Cafe, id: Int, name: String, food: Boolean, onDeleted: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    val label = if (food) "Удалить блюдо" else "Удалить категорию"
    val danger = MaterialTheme.colorScheme.error
    OutlinedButton(
        onClick = { confirm = true },
        enabled = !m.busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(17.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = danger)
    ) { Text(label) }
    if (!confirm) return

    val dishes = if (food) 0 else m.dishes.count { it.category == id }
    val children = if (food) 0 else m.groups.count { it.parent == id }
    val blocked = dishes + children > 0
    val message = when {
        blocked -> buildList {
            if (dishes > 0) add("Блюд в категории — $dishes. Перенесите их в другой раздел или удалите.")
            if (children > 0) add("Подкатегорий — $children. Сначала удалите их.")
        }.joinToString("\n\n")
        food -> "Блюдо исчезнет из меню. В оформленных заказах сохранятся его название, количество и цена."
        else -> "Категория исчезнет из меню. Отменить удаление будет нельзя."
    }
    AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(if (blocked) "Категория «$name» не пуста" else "$label «$name»?") },
        text = { Text(message) },
        confirmButton = {
            if (blocked) {
                TextButton(onClick = { confirm = false }) { Text("Понятно") }
            } else {
                Button(
                    onClick = {
                        confirm = false
                        val path = if (food) "dish/delete" else "category/delete"
                        m.send(path, json("id" to id)) { onDeleted() }
                    },
                    enabled = !m.busy,
                    colors = ButtonDefaults.buttonColors(containerColor = danger)
                ) { Text("Удалить") }
            }
        },
        dismissButton = {
            if (!blocked) TextButton(onClick = { confirm = false }) { Text("Отмена") }
        }
    )
}
