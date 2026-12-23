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

import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

val Ink=Color(0xFF202820)
val Green=Color(0xFF154C3C)
val Muted=Color(0xFF626A62)
val Orange=Color(0xFFBF431B)
val Peach=Color(0xFFFFE7D7)
val Cream=Color(0xFFFCF5EC)
val Paper=Color(0xFFFFFEFB)
val Round=RoundedCornerShape(20.dp)
private val Atlas=staticCompositionLocalOf<ImageBitmap>{error("Нет каталога")}

class MainActivity:ComponentActivity(){
    private val vm:Cafe by viewModels()
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val atlas=assets.open("food.png").use { BitmapFactory.decodeStream(it) }.asImageBitmap()
        setContent{
            CompositionLocalProvider(Atlas provides atlas){
                MaterialTheme(colorScheme=lightColorScheme(primary=Green,background=Paper,surface=Paper,onSurface=Ink,onBackground=Ink)){
                    CafeApp(vm)
                }
            }
        }
    }
}

@Composable fun Photo(index:Int,mod:Modifier){
    val atlas=Atlas.current
    Canvas(mod.clip(RoundedCornerShape(18.dp)).background(Cream)){
        val i=minOf(index,15)
        val w=atlas.width/4
        val h=atlas.height/4
        val side=minOf(size.width,size.height).toInt()
        drawImage(atlas,IntOffset(i%4*w,i/4*h),IntSize(w,h),
            IntOffset((size.width.toInt()-side)/2,(size.height.toInt()-side)/2),IntSize(side,side),
            colorFilter=if(index==16) ColorFilter.tint(Color(0xFFB31543),BlendMode.Overlay) else null)
    }
}
@Composable fun Head(s:String,mod:Modifier=Modifier,size:Int=24)=Text(s,mod,color=Ink,fontSize=size.sp,fontWeight=FontWeight.Bold,lineHeight=(size+5).sp)
@Composable fun Note(s:String,mod:Modifier=Modifier)=Text(s,mod,color=Muted,fontSize=14.sp,lineHeight=19.sp)
@Composable fun Action(label:String,enabled:Boolean=true,click:()->Unit){
    Button(click,Modifier.fillMaxWidth().heightIn(min=52.dp),enabled=enabled,shape=RoundedCornerShape(17.dp),colors=ButtonDefaults.buttonColors(containerColor=Orange)){
        Text(label,fontWeight=FontWeight.Bold,fontSize=16.sp)
    }
}
@Composable fun Field(value:String,hint:String,kind:KeyboardType=KeyboardType.Text,change:(String)->Unit){
    OutlinedTextField(value,change,Modifier.fillMaxWidth(),label={Text(hint)},shape=RoundedCornerShape(15.dp),
        keyboardOptions=KeyboardOptions(keyboardType=kind),singleLine=true,
        visualTransformation=if(kind==KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None)
}
@Composable fun Sheet(content:@Composable ColumnScope.()->Unit){
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp),content=content)
}
@Composable fun Chip(label:String,on:Boolean,click:()->Unit){
    Box(Modifier.clip(CircleShape).background(if(on)Green else Color(0xFFF2F2EB)).clickable(onClick=click).padding(horizontal=17.dp,vertical=11.dp)){
        Text(label,color=if(on)Color.White else Ink,fontWeight=FontWeight.SemiBold,fontSize=15.sp)
    }
}

@Composable private fun NavIcon(page:Page,tint:Color){
    Canvas(Modifier.size(24.dp)){
        val s=size.width/24
        val stroke=Stroke(1.9f*s,cap=StrokeCap.Round,join=StrokeJoin.Round)
        fun line(x:Int,y:Int,a:Int,b:Int)=drawLine(tint,Offset(x*s,y*s),Offset(a*s,b*s),stroke.width,StrokeCap.Round)
        when(page){
            Page.MENU->for(x in listOf(3,14))for(y in listOf(3,14))
                drawRoundRect(tint,Offset(x*s,y*s),Size(7*s,7*s),CornerRadius(2*s),style=stroke)
            Page.CART->{
                line(2,4,5,4);line(5,4,8,16);line(8,16,19,16);line(19,16,22,7);line(22,7,6,7)
                for(x in listOf(9,18))drawCircle(tint,1.6f*s,Offset(x*s,20*s))
            }
            Page.ORDERS->{
                drawRoundRect(tint,Offset(5*s,2*s),Size(14*s,20*s),CornerRadius(3*s),style=stroke)
                line(9,8,15,8);line(9,12,15,12);line(9,16,12,16)
            }
            else->{
                drawCircle(tint,4*s,Offset(12*s,7*s),style=stroke)
                drawArc(tint,180f,180f,false,Offset(4*s,14*s),Size(16*s,14*s),style=stroke)
            }
        }
    }
}
@Composable fun CafeApp(m:Cafe){
    val menuScroll=rememberLazyListState()
    fun back()=m.navigate(when(m.page){
        Page.CHECKOUT->Page.CART
        Page.AUTH->if(m.afterAuth==Page.CHECKOUT) Page.CART else Page.MENU
        Page.ADMIN->Page.PROFILE
        else->Page.MENU
    })
    BackHandler(m.page!=Page.MENU||m.busy){if(!m.busy) back()}
    Surface(Modifier.fillMaxSize(),color=Paper){
        Column(Modifier.safeDrawingPadding().imePadding()){
            if(m.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(m.offline||m.error.isNotEmpty()){
                Row(Modifier.fillMaxWidth().background(Peach).padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(m.error.ifEmpty{"Нет связи с кафе. Меню доступно офлайн."},Modifier.weight(1f).padding(vertical=10.dp),fontSize=14.sp)
                    TextButton({if(m.offline)m.refresh() else m.error=""}){ Text(if(m.offline)"Обновить" else "ОК") }
                }
            }
            Box(Modifier.weight(1f)){
                key(m.page){
                    when(m.page){
                        Page.MENU->Menu(m,menuScroll)
                        Page.CART->Cart(m)
                        Page.AUTH->Auth(m)
                        Page.CHECKOUT->Checkout(m)
                        Page.PROFILE->Profile(m)
                        Page.ORDERS->Orders(m)
                        Page.ADMIN->Admin(m)
                    }
                }
            }
            HorizontalDivider(color=Color(0xFFE9E9E1))
            Row(Modifier.fillMaxWidth().padding(vertical=7.dp)){
                for((p,label) in listOf(Page.MENU to "Меню",Page.CART to "Корзина",Page.ORDERS to "Заказы",Page.PROFILE to "Профиль")){
                    val active=m.page==p||p==Page.CART&&m.page==Page.CHECKOUT
                    val tint=if(active) Orange else Muted
                    Column(Modifier.weight(1f).clip(Round).clickable(enabled=!m.busy){m.navigate(p)}.padding(vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally){
                        Box{
                            NavIcon(p,tint)
                            if(p==Page.CART&&m.basket.count>0) Text(m.basket.count.toString(),Modifier.offset(18.dp,(-3).dp).background(Orange,CircleShape).padding(horizontal=5.dp),color=Color.White,fontSize=11.sp,lineHeight=16.sp)
                        }
                        Text(label,fontSize=12.sp,color=tint,fontWeight=FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    m.selected?.let{ d->
        Dialog({m.selected=null},properties=DialogProperties(usePlatformDefaultWidth=false)){
            Column(Modifier.padding(20.dp).widthIn(max=450.dp).clip(Round).background(Paper).verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Box(Modifier.fillMaxWidth()){
                    DishPhoto(d,Modifier.fillMaxWidth().height(220.dp))
                    Text("✕",Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color.White,CircleShape).clickable{m.selected=null}.padding(12.dp))
                }
                Head(d.name)
                Note(d.portion)
                Text(d.description)
                Note("В комплекте · "+d.extras.joinToString())
                Action("Добавить за "+money(d.price),m.qty(d)<99){m.change(d,1);m.selected=null}
            }
        }
    }
}

@Composable fun Stepper(m:Cafe,d:Dish,mod:Modifier=Modifier){
    val q=m.qty(d)
    Row(mod.heightIn(min=44.dp).clip(RoundedCornerShape(15.dp)).background(Peach),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
        if(q==0){
            Row(Modifier.fillMaxWidth().clickable{m.change(d,1)}.padding(horizontal=14.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                Text(money(d.price),color=Orange,fontWeight=FontWeight.Bold)
                Text("+",fontSize=22.sp,color=Orange,fontWeight=FontWeight.Bold)
            }
        }else{
            TextButton({m.change(d,-1)},Modifier.size(44.dp),contentPadding=PaddingValues(0.dp)){Text("−",fontSize=24.sp,color=Orange)}
            Text(q.toString(),fontWeight=FontWeight.Bold)
            TextButton({m.change(d,1)},Modifier.size(44.dp),enabled=q<99,contentPadding=PaddingValues(0.dp)){Text("+",fontSize=22.sp,color=Orange)}
        }
    }
}

@Composable fun Menu(m:Cafe,scroll:LazyListState){
    val groups=m.groups
    val enabled=groups.filter{g->g.active&&(g.parent==0||groups.any{it.id==g.parent&&it.active})}
    val ids=enabled.filter{m.category==0||it.id==m.category||it.parent==m.category}.map{it.id}
    val dishes=m.dishes.filter{it.available&&it.category in ids}
    Column{
        Row(Modifier.fillMaxWidth().padding(18.dp,12.dp),verticalAlignment=Alignment.CenterVertically){
            Text("КСтолу",Modifier.weight(1f),fontWeight=FontWeight.Black,fontSize=32.sp,letterSpacing=(-1.5).sp,color=Green)
            Text("Доставка",color=Muted,fontSize=14.sp)
            Text(" • ",color=Orange)
            Text("Кафе",fontWeight=FontWeight.SemiBold,color=Green,fontSize=14.sp)
        }
        LazyRow(contentPadding=PaddingValues(horizontal=16.dp,vertical=4.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            item{Chip("Все",m.category==0){m.category=0}}
            items(enabled){g->Chip(g.name,m.category==g.id){m.category=g.id}}
        }
        LaunchedEffect(m.category){if(scroll.firstVisibleItemIndex>0) scroll.scrollToItem(0)}
        BoxWithConstraints(Modifier.fillMaxSize()){
            val cols=if(maxWidth>=700.dp) 4 else if(maxWidth>=540.dp) 3 else 2
            LazyColumn(Modifier.fillMaxSize(),state=scroll,contentPadding=PaddingValues(16.dp,12.dp,16.dp,22.dp),verticalArrangement=Arrangement.spacedBy(18.dp)){
                if(m.category==0) item{
                    Row(Modifier.fillMaxWidth().clip(Round).background(Green).clickable(enabled=!m.busy){m.navigate(Page.PROFILE)}.padding(18.dp,16.dp),verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f)){
                            Text(if(m.user==null)"Бонусы за заказы" else "Мои бонусы · "+m.balance,color=Color.White,fontWeight=FontWeight.Bold,fontSize=19.sp)
                            Text("Вернём 5% после доставки",color=Color(0xFFD8E9DB),fontSize=14.sp)
                        }
                        Box(Modifier.rotate(-12f).background(Color(0xFFFFD18B),CircleShape).size(56.dp),contentAlignment=Alignment.Center){
                            Text("5%",color=Green,fontSize=22.sp,fontWeight=FontWeight.Black)
                        }
                    }
                }
                if(dishes.isEmpty()) item{Note("В этом разделе пока нет блюд.")}
                items(dishes.chunked(cols)){row->
                    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        for(d in row){
                            Column(Modifier.weight(1f)){
                                Column(Modifier.fillMaxWidth().clip(Round).clickable{m.selected=d}){
                                    DishPhoto(d,Modifier.fillMaxWidth().aspectRatio(1.05f))
                                    Spacer(Modifier.height(9.dp))
                                    Text(d.name,fontWeight=FontWeight.Bold,fontSize=17.sp,lineHeight=21.sp,maxLines=2)
                                    Note(d.portion + if(m.qty(d)>0) " · "+money(d.price) else "")
                                }
                                Spacer(Modifier.height(8.dp))
                                Stepper(m,d,Modifier.fillMaxWidth())
                            }
                        }
                        repeat(cols-row.size){Spacer(Modifier.weight(1f))}
                    }
                }
            }
        }
    }
}
