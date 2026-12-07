package mz.meusrecursos

import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assistant
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

private val Forest = Color(0xFF11302A)
private val Paper = Color(0xFFEEF2EF)
private val Gold = Color(0xFFC8962E)
private val Green = Color(0xFF2F7D5B)
private val Red = Color(0xFFB23A48)
private val currency = NumberFormat.getCurrencyInstance(Locale("pt", "MZ")).apply { currency = java.util.Currency.getInstance("MZN") }
private fun money(v: Double) = currency.format(v)
private fun slug(s: String) = java.text.Normalizer.normalize(s.trim().lowercase(), java.text.Normalizer.Form.NFD).replace("\\p{Mn}+".toRegex(), "").replace("[^a-z0-9]+".toRegex(), "-").trim('-').ifBlank { "outros" }

data class Tx(val id: String = "", val tipo: String = "despesa", val valor: Double = 0.0, val data: String = "", val categoria: String = "Outros", val descricao: String = "", val projecto: String = "", val metaId: String = "")
data class Cat(val id: String = "", val nome: String = "", val tipo: String = "despesa", val limite: Double = 0.0)
data class Goal(val id: String = "", val nome: String = "", val alvo: Double = 0.0, val prazo: String = "")
data class Rec(val id: String = "", val tipo: String = "despesa", val descricao: String = "", val valor: Double = 0.0, val categoria: String = "", val dia: Int = 1)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FirebaseApp.initializeApp(this)
        setContent { MeusRecursosApp() }
    }
}

@Composable
fun MeusRecursosApp() {
    val auth = remember { FirebaseAuth.getInstance() }
    var user by remember { mutableStateOf(auth.currentUser) }
    DisposableEffect(auth) { val l = FirebaseAuth.AuthStateListener { user = it.currentUser }; auth.addAuthStateListener(l); onDispose { auth.removeAuthStateListener(l) } }
    MaterialTheme(colorScheme = lightColorScheme(primary = Forest, secondary = Gold, background = Paper, surface = Color.White)) {
        if (user == null) LoginScreen(auth) else FinanceScreen(auth, user!!.uid, user!!.email ?: "Utilizador")
    }
}

@Composable
private fun LoginScreen(auth: FirebaseAuth) {
    var create by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Paper).padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("M  Meus Recursos", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Forest)
        Spacer(Modifier.height(12.dp))
        Text("O seu dinheiro, com um mentor ao seu lado.", style = MaterialTheme.typography.titleLarge, color = Forest)
        Text("Registe ganhos, despesas, limites e metas de poupança.", color = Color.DarkGray)
        Spacer(Modifier.height(28.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !create, onClick = { create = false; error = "" }, label = { Text("Entrar") })
            FilterChip(selected = create, onClick = { create = true; error = "" }, label = { Text("Criar conta") })
        }
        OutlinedTextField(email, { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(pass, { pass = it }, label = { Text("Palavra-passe") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        if (error.isNotBlank()) Text(error, color = Red)
        Spacer(Modifier.height(10.dp))
        Button(onClick = {
            if (email.isBlank() || pass.length < 6) { error = "Introduza email e palavra-passe (mínimo 6 caracteres)."; return@Button }
            busy = true; error = ""
            val task = if (create) auth.createUserWithEmailAndPassword(email.trim(), pass) else auth.signInWithEmailAndPassword(email.trim(), pass)
            task.addOnCompleteListener { busy = false; if (!it.isSuccessful) error = it.exception?.localizedMessage ?: "Não foi possível autenticar." }
        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Aguarde..." else if (create) "Criar conta" else "Entrar") }
        TextButton(onClick = { if (email.isBlank()) error = "Escreva o email primeiro." else auth.sendPasswordResetEmail(email.trim()).addOnCompleteListener { error = if (it.isSuccessful) "Email de recuperação enviado." else "Não foi possível enviar o email." } }) { Text("Esqueci a palavra-passe") }
        Text("Acesso Google: active o fornecedor Google na Firebase Console e configure o OAuth Android para habilitar este método.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
    }
}

@Composable
private fun FinanceScreen(auth: FirebaseAuth, uid: String, email: String) {
    val db = remember { FirebaseFirestore.getInstance() }
    var tx by remember { mutableStateOf(listOf<Tx>()) }
    var cats by remember { mutableStateOf(listOf<Cat>()) }
    var goals by remember { mutableStateOf(listOf<Goal>()) }
    var recs by remember { mutableStateOf(listOf<Rec>()) }
    var tab by remember { mutableIntStateOf(0) }
    var month by remember { mutableStateOf(YearMonth.now().toString()) }
    var notice by remember { mutableStateOf("") }
    val context = LocalContext.current
    val root = remember(uid) { db.collection("users").document(uid) }
    DisposableEffect(uid) {
        val listeners = mutableListOf<ListenerRegistration>()
        fun <T> listen(name: String, decode: (String, Map<String, Any>) -> T, update: (List<T>) -> Unit) {
            listeners += root.collection(name).addSnapshotListener { snap, err -> if (err == null && snap != null) update(snap.documents.mapNotNull { d -> d.data?.let { decode(d.id, it) } }) }
        }
        listen("transacoes", { id, m -> Tx(id, m["tipo"] as? String ?: "despesa", (m["valor"] as? Number)?.toDouble() ?: 0.0, m["data"] as? String ?: "", m["categoria"] as? String ?: "Outros", m["descricao"] as? String ?: "", m["projecto"] as? String ?: "", m["metaId"] as? String ?: "") }) { tx = it }
        listen("categorias", { id, m -> Cat(id, m["nome"] as? String ?: id, m["tipo"] as? String ?: "despesa", (m["limite"] as? Number)?.toDouble() ?: 0.0) }) { cats = it }
        listen("metas", { id, m -> Goal(id, m["nome"] as? String ?: "", (m["alvo"] as? Number)?.toDouble() ?: 0.0, m["prazo"] as? String ?: "") }) { goals = it }
        listen("recorrentes", { id, m -> Rec(id, m["tipo"] as? String ?: "despesa", m["descricao"] as? String ?: "", (m["valor"] as? Number)?.toDouble() ?: 0.0, m["categoria"] as? String ?: "", (m["dia"] as? Number)?.toInt() ?: 1) }) { recs = it }
        onDispose { listeners.forEach { it.remove() } }
    }
    val monthTx = tx.filter { it.data.startsWith(month) }.sortedByDescending { it.data }
    val gains = monthTx.filter { it.tipo == "ganho" }.sumOf { it.valor }
    val expenses = monthTx.filter { it.tipo == "despesa" && slug(it.categoria) != "poupanca" }.sumOf { it.valor }
    val saved = monthTx.filter { it.tipo == "despesa" && slug(it.categoria) == "poupanca" }.sumOf { it.valor }
    Scaffold(containerColor = Paper, topBar = {
        TopAppBarCompat(title = "Meus Recursos", subtitle = email.substringBefore('@'), onExit = { auth.signOut() })
    }, bottomBar = {
        NavigationBar(containerColor = Color.White) {
            val labels = listOf("Resumo", "Movimentos", "Mentor", "Metas", "Mais")
            val icons = listOf(Icons.Default.Home, Icons.Default.ReceiptLong, Icons.Default.Assistant, Icons.Default.Flag, Icons.Default.Menu)
            labels.forEachIndexed { i, label -> NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(icons[i], null) }, label = { Text(label) }) }
        }
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (notice.isNotBlank()) { Text(notice, Modifier.fillMaxWidth().background(Color(0xFFE5EDE8)).padding(8.dp), color = Forest); LaunchedEffect(notice) { kotlinx.coroutines.delay(2600); notice = "" } }
            when (tab) {
                0 -> SummaryScreen(month, { month = it }, gains, expenses, saved, monthTx, cats)
                1 -> MovementsScreen(monthTx, cats, onSave = { data ->
                    val cat = data["categoria"] as String; val type = data["tipo"] as String
                    val cid = slug(cat)
                    root.collection("categorias").document(cid).get().addOnSuccessListener { d -> if (!d.exists()) root.collection("categorias").document(cid).set(mapOf("nome" to cat, "tipo" to type, "limite" to 0)) }
                    root.collection("transacoes").add(data).addOnSuccessListener { notice = "Movimento guardado." }.addOnFailureListener { notice = "Erro ao guardar movimento." }
                }, onDelete = { id -> root.collection("transacoes").document(id).delete() })
                2 -> MentorScreen(tx, cats, month, onAction = { action ->
                    when (action.first) {
                        "tx" -> { val data = action.second; val cat = data["categoria"] as String; root.collection("categorias").document(slug(cat)).set(mapOf("nome" to cat, "tipo" to data["tipo"], "limite" to 0), com.google.firebase.firestore.SetOptions.merge()); root.collection("transacoes").add(data).addOnSuccessListener { notice = "Movimento registado pelo mentor." } }
                        "limit" -> { val cat = action.second["categoria"] as String; root.collection("categorias").document(slug(cat)).set(mapOf("nome" to cat, "tipo" to "despesa", "limite" to action.second["valor"]), com.google.firebase.firestore.SetOptions.merge()); notice = "Limite actualizado." }
                    }
                })
                3 -> GoalsScreen(goals, tx, onCreate = { data -> root.collection("metas").add(data).addOnSuccessListener { notice = "Meta criada." } }, onSave = { goal, value -> root.collection("categorias").document("poupanca").set(mapOf("nome" to "Poupança", "tipo" to "despesa", "limite" to 0), com.google.firebase.firestore.SetOptions.merge()); root.collection("transacoes").add(mapOf("tipo" to "despesa", "valor" to value, "data" to LocalDate.now().toString(), "categoria" to "Poupança", "descricao" to "Meta: ${goal.nome}", "projecto" to "", "metaId" to goal.id)).addOnSuccessListener { notice = "Poupança registada." } }, onDelete = { root.collection("metas").document(it).delete() })
                else -> MoreScreen(cats, recs, tx, month, onLimit = { c, v -> root.collection("categorias").document(c.id).update("limite", v) }, onRecurring = { data -> root.collection("recorrentes").add(data).addOnSuccessListener { notice = "Recorrente guardado." } }, onLaunch = {
                    recs.forEach { r -> val id = "${r.id}_$month"; root.collection("transacoes").document(id).set(mapOf("tipo" to r.tipo, "valor" to r.valor, "data" to "$month-${r.dia.toString().padStart(2, '0')}", "categoria" to r.categoria, "descricao" to r.descricao, "projecto" to "")) }; notice = "Recorrentes lançados no mês."
                }, onDeleteRec = { root.collection("recorrentes").document(it).delete() }, onExportCsv = { shareCsv(context, monthTx, month) }, onExportPdf = { sharePdf(context, month, gains, expenses, saved, monthTx) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun TopAppBarCompat(title: String, subtitle: String, onExit: () -> Unit) {
    TopAppBar(title = { Column { Text(title, fontWeight = FontWeight.Bold); Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Color.LightGray) } }, actions = { TextButton(onClick = onExit) { Text("Sair", color = Color.White) } }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Forest, titleContentColor = Color.White))
}

@Composable private fun SummaryScreen(month: String, setMonth: (String) -> Unit, gains: Double, expenses: Double, saved: Double, tx: List<Tx>, cats: List<Cat>) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(month, setMonth, label = { Text("Mês (AAAA-MM)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Card(colors = CardDefaults.cardColors(containerColor = Forest), shape = RoundedCornerShape(18.dp)) { Column(Modifier.padding(20.dp)) { Text("Saldo do mês", color = Color.White); Text(money(gains - expenses - saved), color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold); Text("Ganhos menos despesas e poupança", color = Color.LightGray) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Metric("Ganhos", gains, Green, Modifier.weight(1f)); Metric("Despesas", expenses, Red, Modifier.weight(1f)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Metric("Poupado", saved, Forest, Modifier.weight(1f)); Metric("Sobra", gains - expenses - saved, if (gains >= expenses + saved) Green else Red, Modifier.weight(1f)) }
        Text("Despesas por categoria", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        val byCat = tx.filter { it.tipo == "despesa" && slug(it.categoria) != "poupanca" }.groupBy { it.categoria }.mapValues { e -> e.value.sumOf { it.valor } }.toList().sortedByDescending { it.second }
        byCat.forEach { (name, value) -> val limit = cats.firstOrNull { it.id == slug(name) }?.limite ?: 0.0; Column { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(name); Text(money(value) + if (limit > 0) " / ${money(limit)}" else "") }; LinearProgressIndicator(progress = { (if (limit > 0) (value / limit).coerceIn(0.0, 1.0) else (value / expenses.coerceAtLeast(1.0)).coerceIn(0.0, 1.0)).toFloat() }, modifier = Modifier.fillMaxWidth(), color = if (limit > 0 && value > limit) Red else Forest) } }
        if (byCat.isEmpty()) Text("Sem despesas neste mês.", color = Color.Gray)
    }
}

@Composable private fun Metric(label: String, value: Double, color: Color, modifier: Modifier = Modifier) { Card(modifier, colors = CardDefaults.cardColors(containerColor = Color.White)) { Column(Modifier.padding(12.dp)) { Text(label, color = Color.Gray); Text(money(value), color = color, fontWeight = FontWeight.Bold) } } }

@Composable private fun MovementsScreen(tx: List<Tx>, cats: List<Cat>, onSave: (Map<String, Any>) -> Unit, onDelete: (String) -> Unit) {
    var type by remember { mutableStateOf("despesa") }; var value by remember { mutableStateOf("") }; var date by remember { mutableStateOf(LocalDate.now().toString()) }; var category by remember { mutableStateOf("") }; var description by remember { mutableStateOf("") }; var project by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Novo movimento", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Row { FilterChip(type == "despesa", { type = "despesa" }, label = { Text("Despesa") }); Spacer(Modifier.width(8.dp)); FilterChip(type == "ganho", { type = "ganho" }, label = { Text("Ganho") }) }
        OutlinedTextField(value, { value = it }, label = { Text("Valor (MZN)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(date, { date = it }, label = { Text("Data (AAAA-MM-DD)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(category, { category = it }, label = { Text("Categoria") }, modifier = Modifier.fillMaxWidth())
        if (cats.isNotEmpty()) Text("Sugestões: ${cats.take(8).joinToString { it.nome }}", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        OutlinedTextField(description, { description = it }, label = { Text("Descrição") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(project, { project = it }, label = { Text("Projecto (opcional)") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { val v = value.replace(" ", "").replace(",", ".").toDoubleOrNull(); if (v != null && v > 0 && category.isNotBlank() && date.length == 10) { onSave(mapOf("tipo" to type, "valor" to v, "data" to date, "categoria" to category.trim(), "descricao" to description.trim(), "projecto" to project.trim())); value = ""; description = ""; project = "" } }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Text("Guardar movimento") }
        Divider(); Text("Movimentos deste mês", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        tx.forEach { t -> ListItem(headlineContent = { Text(t.descricao.ifBlank { t.categoria }) }, supportingContent = { Text("${t.data} · ${t.categoria}${if (t.projecto.isNotBlank()) " · ${t.projecto}" else ""}") }, trailingContent = { Row(verticalAlignment = Alignment.CenterVertically) { Text(money(t.valor), color = if (t.tipo == "ganho") Green else Red); TextButton(onClick = { onDelete(t.id) }) { Text("Apagar") } } }) }
    }
}

@Composable private fun MentorScreen(tx: List<Tx>, cats: List<Cat>, month: String, onAction: (Pair<String, Map<String, Any>>) -> Unit) {
    var message by remember { mutableStateOf("") }; var reply by remember { mutableStateOf("Olá! Sou o seu mentor financeiro. Experimente: ‘gastei 350 no almoço’, ‘recebi 3000 de biscate’, ‘como estou?’ ou ‘limite de lazer 3000’.") }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Mentor financeiro", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) { Text(reply, Modifier.padding(16.dp)) }
        OutlinedTextField(message, { message = it }, label = { Text("Escreva o que gastou ou recebeu") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            val raw = message.trim(); val normalized = java.text.Normalizer.normalize(raw.lowercase(), java.text.Normalizer.Form.NFD).replace("\\p{Mn}+".toRegex(), "")
            val number = Regex("(\\d{1,3}(?:[. ]\\d{3})+|\\d+)(?:[,](\\d{1,2}))?").find(normalized)
            val amount = number?.value?.replace(" ", "")?.replace(".", "")?.replace(",", ".")?.toDoubleOrNull()
            when {
                Regex("como estou|resumo|balanco").containsMatchIn(normalized) -> { val m = tx.filter { it.data.startsWith(month) }; val g = m.filter { it.tipo == "ganho" }.sumOf { it.valor }; val d = m.filter { it.tipo == "despesa" && slug(it.categoria) != "poupanca" }.sumOf { it.valor }; reply = "Este mês ganhou ${money(g)} e gastou ${money(d)}. Saldo: ${money(g - d)}." }
                Regex("posso gastar|hoje").containsMatchIn(normalized) && amount == null -> { val spent = tx.filter { it.data.startsWith(month) && it.tipo == "despesa" }.groupBy { slug(it.categoria) }.mapValues { e -> e.value.sumOf { it.valor } }; val remaining = cats.filter { it.tipo == "despesa" && it.limite > 0 && it.id !in listOf("renda", "poupanca") }.sumOf { (it.limite - (spent[it.id] ?: 0.0)).coerceAtLeast(0.0) }; val days = YearMonth.now().lengthOfMonth() - LocalDate.now().dayOfMonth + 1; reply = "Tem ${money(remaining)} disponíveis nos limites variáveis. Referência diária: ${money(remaining / days)}." }
                normalized.startsWith("limite") && amount != null -> { val cat = normalized.substringAfter("limite").replace(Regex("^(de |do |da )"), "").replace(number.value, "").trim().ifBlank { "Outros" }.replaceFirstChar { it.uppercase() }; onAction("limit" to mapOf("categoria" to cat, "valor" to amount)); reply = "Limite mensal de $cat definido para ${money(amount)}." }
                amount != null -> { val gain = Regex("recebi|salario|ganhei|biscate|entrou").containsMatchIn(normalized); val cat = when { gain && normalized.contains("salario") -> "Salário"; gain -> "Biscates"; Regex("almoco|jantar|comida|mercado|pao|lanche|cafe").containsMatchIn(normalized) -> "Alimentação"; Regex("chapa|taxi|txopela|combust|gasolina|transporte").containsMatchIn(normalized) -> "Transporte"; Regex("cinema|festa|saida|jogo|passeio").containsMatchIn(normalized) -> "Lazer"; Regex("renda|luz|agua|internet|credelec").containsMatchIn(normalized) -> "Renda"; else -> "Outros" }; onAction("tx" to mapOf("tipo" to if (gain) "ganho" else "despesa", "valor" to amount, "data" to LocalDate.now().toString(), "categoria" to cat, "descricao" to raw, "projecto" to "")); reply = "${if (gain) "Ganho" else "Despesa"} de ${money(amount)} identificado em $cat. O registo foi enviado para a sua conta." }
                else -> reply = "Não percebi. Tente ‘gastei 350 no almoço’, ‘recebi 3000 de biscate’, ‘como estou?’ ou ‘limite de lazer 3000’."
            }; message = ""
        }, modifier = Modifier.fillMaxWidth()) { Text("Enviar ao mentor") }
        Text("Sugestões rápidas", fontWeight = FontWeight.Bold)
        listOf("Como estou este mês?", "Quanto posso gastar hoje?", "Gastei 350 no almoço", "Limite de lazer 3000").forEach { TextButton(onClick = { message = it }) { Text(it) } }
    }
}

@Composable private fun GoalsScreen(goals: List<Goal>, tx: List<Tx>, onCreate: (Map<String, Any>) -> Unit, onSave: (Goal, Double) -> Unit, onDelete: (String) -> Unit) {
    var name by remember { mutableStateOf("") }; var target by remember { mutableStateOf("") }; var deadline by remember { mutableStateOf(YearMonth.now().toString()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Metas de poupança", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        OutlinedTextField(name, { name = it }, label = { Text("Nome da meta") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(target, { target = it }, label = { Text("Valor alvo (MZN)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(deadline, { deadline = it }, label = { Text("Prazo (AAAA-MM)") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { val v = target.toDoubleOrNull(); if (name.isNotBlank() && v != null && v > 0) { onCreate(mapOf("nome" to name.trim(), "alvo" to v, "prazo" to deadline)); name = ""; target = "" } }, modifier = Modifier.fillMaxWidth()) { Text("Criar meta") }
        goals.forEach { g -> val current = tx.filter { it.metaId == g.id }.sumOf { it.valor }; val pct = if (g.alvo > 0) (current / g.alvo).coerceIn(0.0, 1.0).toFloat() else 0f
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) { Column(Modifier.padding(14.dp)) { Text(g.nome, fontWeight = FontWeight.Bold); Text("${money(current)} de ${money(g.alvo)} · prazo ${g.prazo}"); LinearProgressIndicator({ pct }, Modifier.fillMaxWidth(), color = Green); var add by remember(g.id) { mutableStateOf("") }; OutlinedTextField(add, { add = it }, label = { Text("Valor a poupar") }); Row { Button(onClick = { add.toDoubleOrNull()?.takeIf { it > 0 }?.let { onSave(g, it); add = "" } }) { Text("Poupar") }; TextButton(onClick = { onDelete(g.id) }) { Text("Apagar") } } } }
        }
        if (goals.isEmpty()) Text("Ainda não tem metas criadas.", color = Color.Gray)
    }
}

@Composable private fun MoreScreen(cats: List<Cat>, recs: List<Rec>, tx: List<Tx>, month: String, onLimit: (Cat, Double) -> Unit, onRecurring: (Map<String, Any>) -> Unit, onLaunch: () -> Unit, onDeleteRec: (String) -> Unit, onExportCsv: () -> Unit, onExportPdf: () -> Unit) {
    var desc by remember { mutableStateOf("") }; var value by remember { mutableStateOf("") }; var category by remember { mutableStateOf("") }; var day by remember { mutableStateOf("1") }; var type by remember { mutableStateOf("despesa") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Categorias e limites", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        cats.forEach { c -> if (c.tipo == "despesa") { var lim by remember(c.id, c.limite) { mutableStateOf(if (c.limite == 0.0) "" else c.limite.toString()) }; Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(c.nome, fontWeight = FontWeight.Medium); Text("Limite mensal", style = MaterialTheme.typography.labelSmall, color = Color.Gray) }; OutlinedTextField(lim, { lim = it }, modifier = Modifier.width(130.dp), singleLine = true); TextButton(onClick = { lim.toDoubleOrNull()?.let { onLimit(c, it) } }) { Text("Guardar") } } } }
        Divider(); Text("Movimentos recorrentes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Row { FilterChip(type == "despesa", { type = "despesa" }, label = { Text("Despesa") }); Spacer(Modifier.width(8.dp)); FilterChip(type == "ganho", { type = "ganho" }, label = { Text("Ganho") }) }
        OutlinedTextField(desc, { desc = it }, label = { Text("Descrição") }, modifier = Modifier.fillMaxWidth()); OutlinedTextField(value, { value = it }, label = { Text("Valor (MZN)") }, modifier = Modifier.fillMaxWidth()); OutlinedTextField(category, { category = it }, label = { Text("Categoria") }, modifier = Modifier.fillMaxWidth()); OutlinedTextField(day, { day = it }, label = { Text("Dia do mês (1-28)") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { val v = value.toDoubleOrNull(); val d = day.toIntOrNull(); if (desc.isNotBlank() && category.isNotBlank() && v != null && v > 0 && d != null && d in 1..28) { onRecurring(mapOf("tipo" to type, "descricao" to desc.trim(), "valor" to v, "categoria" to category.trim(), "dia" to d!!)); desc = ""; value = "" } }, modifier = Modifier.fillMaxWidth()) { Text("Guardar recorrente") }
        recs.forEach { r -> ListItem(headlineContent = { Text(r.descricao) }, supportingContent = { Text("${r.categoria} · dia ${r.dia} · ${money(r.valor)}") }, trailingContent = { TextButton(onClick = { onDeleteRec(r.id) }) { Text("Apagar") } }) }
        OutlinedButton(onClick = onLaunch, modifier = Modifier.fillMaxWidth()) { Text("Lançar recorrentes em $month") }
        Divider(); Text("Projectos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        val projects = tx.filter { it.projecto.isNotBlank() }.groupBy { it.projecto }
        if (projects.isEmpty()) Text("Adicione o nome do projecto num movimento para o acompanhar.", color = Color.Gray)
        projects.forEach { (name, items) -> Text("$name · ${items.size} movimentos · gastos ${money(items.filter { it.tipo == "despesa" }.sumOf { it.valor })} · ganhos ${money(items.filter { it.tipo == "ganho" }.sumOf { it.valor })}") }
        Divider(); Text("Relatórios de $month", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Button(onClick = onExportPdf, modifier = Modifier.fillMaxWidth()) { Text("Exportar relatório PDF") }; OutlinedButton(onClick = onExportCsv, modifier = Modifier.fillMaxWidth()) { Text("Exportar movimentos CSV") }
    }
}

private fun shareCsv(context: android.content.Context, tx: List<Tx>, month: String) {
    val csv = buildString { append("data;tipo;categoria;descricao;projecto;valor\n"); tx.forEach { t -> append(listOf(t.data, t.tipo, t.categoria, t.descricao, t.projecto, t.valor.toString()).joinToString(";") { "\"${it.replace("\"", "\"\"")}\"" } + "\n") } }
    val file = java.io.File(context.cacheDir, "movimentos-$month.csv"); file.writeText("\uFEFF$csv", Charsets.UTF_8)
    val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".provider", file)
    val intent = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(intent, "Exportar CSV"))
}

private fun sharePdf(context: android.content.Context, month: String, gains: Double, expenses: Double, saved: Double, tx: List<Tx>) {
    val doc = PdfDocument(); val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create()); val paint = Paint().apply { textSize = 16f; color = android.graphics.Color.BLACK }
    var y = 60f; page.canvas.drawText("Meus Recursos - Relatório $month", 40f, y, paint); y += 35
    listOf("Ganhos: ${money(gains)}", "Despesas: ${money(expenses)}", "Poupança: ${money(saved)}", "Saldo: ${money(gains - expenses - saved)}", "", "Movimentos:").forEach { page.canvas.drawText(it, 40f, y, paint); y += 24 }
    tx.take(25).forEach { if (y < 800) { page.canvas.drawText("${it.data} | ${it.categoria} | ${it.descricao.take(28)} | ${money(it.valor)}", 40f, y, paint); y += 20 } }
    doc.finishPage(page); val file = java.io.File(context.cacheDir, "relatorio-$month.pdf"); file.outputStream().use { doc.writeTo(it) }; doc.close()
    val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".provider", file)
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Exportar PDF"))
}
