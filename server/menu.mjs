const groups=[
 ['pizza','Пицца'],['roll','Роллы'],['hot','Горячее'],['noodle','Лапша','hot'],
 ['soup','Супы','hot'],['snack','Закуски'],['drink','Напитки']
]
const dishes=[
 ['pizza','Пепперони','Пикантные колбаски, моцарелла и томатный соус','30 см',549],
 ['pizza','Маргарита','Спелые томаты, моцарелла и свежий базилик','30 см',449],
 ['pizza','Четыре сыра','Моцарелла, пармезан, чеддер и дорблю на сливочной основе','30 см',599],
 ['pizza','Цыплёнок BBQ','Курица, красный лук, моцарелла и дымный соус барбекю','30 см',579],
 ['roll','Филадельфия','Лосось, сливочный сыр, огурец, рис и нори','8 шт. · 250 г',489],
 ['roll','Калифорния','Снежный краб, авокадо, огурец и икра масаго','8 шт. · 220 г',399],
 ['roll','Каппа маки','Огурец, рис, нори и кунжут','8 шт. · 130 г',189],
 ['roll','Запечённый лосось','Лосось, рис, нори и румяная сырная шапочка','8 шт. · 260 г',459],
 ['noodle','Удон с курицей','Пшеничная лапша, курица, сладкий перец и терияки','320 г',349],
 ['noodle','Соба с говядиной','Гречневая лапша, говядина, овощи и кунжут','310 г',399],
 ['soup','Том ям','Острый бульон с кокосовым молоком, креветками, грибами и лаймом','350 мл',449],
 ['soup','Куриный суп','Куриный бульон, домашняя лапша, морковь и зелень','300 мл',219],
 ['snack','Наггетсы','Куриное филе в хрустящей панировке','6 шт. · 150 г',209],
 ['snack','Картофель фри','Золотистый картофель с морской солью','150 г',159],
 ['drink','Лимонад','Лимон, мята, сахарный сироп и газированная вода','400 мл',149],
 ['drink','Кола','Газированный напиток со льдом','400 мл',129],
 ['drink','Клюквенный морс','Клюква, сахар и вода','400 мл',139]
]
export async function seed(db){
 // An administrator may have intentionally removed every category.
 if((await db.query('SELECT is_called FROM categories_id_seq')).rows[0].is_called) return
 for(const [code,name,parent] of groups) await db.query('INSERT INTO categories(code,name,parent_id) VALUES($1,$2,(SELECT id FROM categories WHERE code=$3))',[code,name,parent])
 const kits={roll:['Палочки','Имбирь','Соевый соус'],noodle:['Вилка'],soup:['Ложка'],drink:['Трубочка']}
 for(const [i,[group,name,desc,portion,price]] of dishes.entries()){
   const extras=['Салфетки',...(kits[group]||[])]
   await db.query('INSERT INTO dishes(category_id,name,description,portion,price_minor,photo,extras) SELECT id,$2,$3,$4,$5,$6,$7 FROM categories WHERE code=$1',[group,name,desc,portion,price*100,i,extras])
 }
}
