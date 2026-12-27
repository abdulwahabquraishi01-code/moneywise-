package com.moneywise.android

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.CustomCredential
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val Navy = Color(0xFF17243A)
private val Green = Color(0xFF16865B)
private val Bg = Color(0xFFF4F7FB)
private val Red = Color(0xFFC64C3D)

private fun t(urdu: Boolean, ur: String, en: String) = if (urdu) ur else en
private fun money(v: Double) = String.format(Locale.US, "%,.2f", v)
private fun dateText(x: Long) =
    if (x <= 0) "" else SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date(x))

suspend fun <T> Task<T>.awaitCompat(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { if (c.isActive) c.resume(it) }
    addOnFailureListener { if (c.isActive) c.resumeWithException(it) }
    addOnCanceledListener { c.cancel() }
}

class MainActivity : ComponentActivity() {
    private val auth by lazy { FirebaseAuth.getInstance() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            FirebaseApp.initializeApp(this)
            setContent {
                MaterialTheme(colorScheme = lightColorScheme(primary = Green, background = Bg, surface = Color.White)) {
                    App(auth, { googleSignIn() }, { url ->
                        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
                    })
                }
            }
        } catch (e: Exception) {
            setContent {
                Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
                    Text("App Error", fontWeight = FontWeight.Bold, color = Red)
                    Spacer(Modifier.height(12.dp)); Text(e.toString())
                    Spacer(Modifier.height(12.dp)); Text(e.stackTraceToString())
                }
            }
        }
    }

    private suspend fun googleSignIn(): String {
        val id = getString(R.string.google_web_client_id)
        require(id.isNotBlank() && !id.startsWith("YOUR_")) { "Google Web Client ID is missing" }
        val nonce = MessageDigest.getInstance("SHA-256")
            .digest(UUID.randomUUID().toString().toByteArray())
            .joinToString("") { "%02x".format(it) }
        val option = GetGoogleIdOption.Builder().setServerClientId(id)
            .setFilterByAuthorizedAccounts(false).setAutoSelectEnabled(false).setNonce(nonce).build()
        val result = CredentialManager.create(this).getCredential(
            this, GetCredentialRequest.Builder().addCredentialOption(option).build())
        val cred = result.credential
        if (cred !is CustomCredential || cred.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
            error("Google sign in failed")
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).awaitCompat()
        saveProfile(auth)
        return "OK"
    }
}

private suspend fun saveProfile(auth: FirebaseAuth) {
    val u = auth.currentUser ?: return
    FirebaseFirestore.getInstance().collection("users").document(u.uid).set(
        mapOf("uid" to u.uid, "name" to (u.displayName ?: ""),
            "email" to (u.email ?: "").lowercase(),
            "emailVerified" to u.isEmailVerified,
            "updatedAt" to System.currentTimeMillis()),
        SetOptions.merge()).awaitCompat()
}

private data class Entry(val id: String = "", val title: String = "", val amount: Double = 0.0,
    val kind: String = "Expense", val category: String = "Other", val createdAt: Long = 0L)

private data class WalletTx(val id: String = "", val type: String = "", val amount: Double = 0.0,
    val otherEmail: String = "", val status: String = "", val createdAt: Long = 0L)

@Composable
private fun App(auth: FirebaseAuth, onGoogle: suspend () -> String, onLink: (String) -> Unit) {
    var urdu by rememberSaveable { mutableStateOf(true) }
    var user by remember { mutableStateOf(auth.currentUser) }
    DisposableEffect(auth) {
        val l = FirebaseAuth.AuthStateListener { user = it.currentUser }
        auth.addAuthStateListener(l); onDispose { auth.removeAuthStateListener(l) }
    }
    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("MoneyWise", fontWeight = FontWeight.Bold, color = Navy)
            OutlinedButton(onClick = { urdu = !urdu }) {
                Icon(Icons.Default.Language, null); Spacer(Modifier.width(6.dp))
                Text(if (urdu) "English" else "اردو")
            }
        }
        Box(Modifier.weight(1f)) {
            when {
                user == null -> AuthScreen(auth, onGoogle, urdu)
                user?.isEmailVerified == false &&
                    user?.providerData?.none { it.providerId == "google.com" } == true -> VerifyScreen(auth, urdu)
                else -> HomeScreen(auth, onLink, urdu)
            }
        }
    }
}

@Composable
private fun AuthScreen(auth: FirebaseAuth, onGoogle: suspend () -> String, urdu: Boolean) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var register by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.Center) {
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Surface(Modifier.size(64.dp), shape = CircleShape, color = Green) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.AccountBalanceWallet, null, tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                }
                Text("MoneyWise", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Navy)
                Text("by Kinetix Digital PVT LTD", color = Color.Gray)
                Text(t(urdu, if (register) "نیا اکاؤنٹ بنائیں" else "اپنے اکاؤنٹ میں داخل ہوں",
                    if (register) "Create a new account" else "Sign in to your account"),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(email, { email = it.trim() },
                    { Text(t(urdu, "ای میل ایڈریس", "Email Address")) },
                    Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                OutlinedTextField(password, { password = it },
                    { Text(t(urdu, "پاس ورڈ، کم از کم چھ حروف", "Password, at least 6 characters")) },
                    Modifier.fillMaxWidth(), singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                Button(onClick = {
                    scope.launch {
                        busy = true; message = ""
                        try {
                            if (register) {
                                auth.createUserWithEmailAndPassword(email, password).awaitCompat()
                                auth.currentUser?.sendEmailVerification()?.awaitCompat(); auth.signOut()
                                message = t(urdu, "اکاؤنٹ بن گیا ہے۔ پہلے اپنی ای میل کی تصدیق کریں۔",
                                    "Account created. Please verify your email first.")
                            } else {
                                auth.signInWithEmailAndPassword(email, password).awaitCompat()
                                if (auth.currentUser?.isEmailVerified != true &&
                                    auth.currentUser?.providerData?.none { it.providerId == "google.com" } == true) {
                                    auth.currentUser?.sendEmailVerification()?.awaitCompat(); auth.signOut()
                                    message = t(urdu, "براہ کرم پہلے اپنی ای میل کی تصدیق کریں۔",
                                        "Please verify your email first.")
                                } else saveProfile(auth)
                            }
                        } catch (e: Exception) { message = e.localizedMessage ?: t(urdu, "عمل مکمل نہیں ہو سکا۔", "Something went wrong.") }
                        busy = false
                    }
                }, enabled = !busy && email.contains("@") && password.length >= 6,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(t(urdu, if (register) "اکاؤنٹ بنائیں" else "داخل ہوں",
                        if (register) "Create Account" else "Login"))
                }
                OutlinedButton(onClick = {
                    scope.launch {
                        busy = true
                        message = try { onGoogle(); "" } catch (e: Exception) {
                            e.localizedMessage ?: t(urdu, "گوگل سے داخلہ نہیں ہو سکا۔", "Google sign in failed.")
                        }; busy = false
                    }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.AccountCircle, null); Spacer(Modifier.width(8.dp))
                    Text(t(urdu, "گوگل کے ذریعے جاری رکھیں", "Continue with Google"))
                }
                TextButton(onClick = { register = !register; message = "" }, Modifier.fillMaxWidth()) {
                    Text(t(urdu, if (register) "پہلے سے اکاؤنٹ ہے؟ داخل ہوں" else "نیا اکاؤنٹ بنائیں",
                        if (register) "Already have an account? Login" else "Create a new account"))
                }
                TextButton(onClick = {
                    if (email.contains("@")) auth.sendPasswordResetEmail(email).addOnCompleteListener {
                        message = if (it.isSuccessful)
                            t(urdu, "پاس ورڈ تبدیل کرنے کی ای میل بھیج دی گئی ہے۔", "Password reset email sent.")
                        else it.exception?.localizedMessage ?: t(urdu, "ای میل نہیں بھیجی جا سکی۔", "Email could not be sent.")
                    } else message = t(urdu, "پہلے درست ای میل لکھیں۔", "Enter a valid email first.")
                }, Modifier.fillMaxWidth()) { Text(t(urdu, "پاس ورڈ بھول گئے؟", "Forgot Password?")) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (message.isNotBlank()) Text(message, color = Green)
            }
        }
    }
}

@Composable
private fun VerifyScreen(auth: FirebaseAuth, urdu: Boolean) {
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.MarkEmailRead, null, tint = Green, modifier = Modifier.size(58.dp))
        Spacer(Modifier.height(12.dp))
        Text(t(urdu, "ای میل کی تصدیق", "Email Verification"), style = MaterialTheme.typography.headlineSmall)
        Text(auth.currentUser?.email.orEmpty())
        Text(message.ifBlank { t(urdu, "جاری رکھنے کے لیے اپنی ای میل کی تصدیق کریں۔", "Verify your email to continue.") })
        Spacer(Modifier.height(12.dp))
        Button(onClick = {
            scope.launch {
                try {
                    auth.currentUser?.sendEmailVerification()?.awaitCompat()
                    message = t(urdu, "تصدیق کی ای میل دوبارہ بھیج دی گئی ہے۔", "Verification email sent again.")
                } catch (e: Exception) { message = e.localizedMessage ?: "" }
            }
        }) { Text(t(urdu, "تصدیق کی ای میل دوبارہ بھیجیں", "Resend Verification Email")) }
        OutlinedButton(onClick = { auth.signOut() }) { Text(t(urdu, "واپس جائیں", "Back to Login")) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(auth: FirebaseAuth, onLink: (String) -> Unit, urdu: Boolean) {
    val user = auth.currentUser ?: return
    val db = remember { FirebaseFirestore.getInstance() }
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf("Overview") }
    var entries by remember { mutableStateOf(emptyList<Entry>()) }
    var txs by remember { mutableStateOf(emptyList<WalletTx>()) }
    var walletBalance by remember { mutableStateOf(0.0) }
    var budget by remember { mutableStateOf(0.0) }
    var goal by remember { mutableStateOf(0.0) }
    var showAdd by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    DisposableEffect(user.uid) {
        val a = db.collection("users").document(user.uid).collection("entries")
            .orderBy("createdAt", Query.Direction.DESCENDING).addSnapshotListener { s, e ->
                if (e != null) message = e.localizedMessage ?: ""
                else entries = s?.documents?.map {
                    Entry(it.id, it.getString("title") ?: "", it.getDouble("amount") ?: 0.0,
                        it.getString("kind") ?: "Expense", it.getString("category") ?: "Other",
                        it.getLong("createdAt") ?: 0L)
                } ?: emptyList()
            }
        val b = db.collection("users").document(user.uid).addSnapshotListener { s, _ ->
            walletBalance = s?.getDouble("balance") ?: 0.0
            budget = s?.getDouble("monthlyBudget") ?: 0.0
            goal = s?.getDouble("savingsGoal") ?: 0.0
        }
        val c = db.collection("users").document(user.uid).collection("walletTransactions")
            .orderBy("createdAt", Query.Direction.DESCENDING).addSnapshotListener { s, _ ->
                txs = s?.documents?.map {
                    WalletTx(it.id, it.getString("type") ?: "", it.getDouble("amount") ?: 0.0,
                        it.getString("otherEmail") ?: "", it.getString("status") ?: "",
                        it.getLong("createdAt") ?: 0L)
                } ?: emptyList()
            }
        onDispose { a.remove(); b.remove(); c.remove() }
    }

    val income = entries.filter { it.kind == "Income" }.sumOf { it.amount }
    val expense = entries.filter { it.kind == "Expense" }.sumOf { it.amount }
    val monthStart = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val monthExpense = entries.filter { it.kind == "Expense" && it.createdAt >= monthStart }.sumOf { it.amount }

    Scaffold(
        topBar = {
            TopAppBar(title = {
                Column {
                    Text("MoneyWise", fontWeight = FontWeight.Bold)
                    Text(t(urdu, "ذاتی مالی ریکارڈ", "Personal Finance Record"),
                        style = MaterialTheme.typography.labelSmall)
                }
            }, actions = {
                IconButton(onClick = { auth.signOut() }) { Icon(Icons.Default.Logout, null) }
            })
        },
        bottomBar = {
            NavigationBar {
                listOf(
                    "Overview" to Icons.Default.Home,
                    "Transactions" to Icons.Default.ReceiptLong,
                    "Reports" to Icons.Default.BarChart,
                    "Wallet" to Icons.Default.AccountBalanceWallet,
                    "Company" to Icons.Default.Business
                ).forEach { (name, icon) ->
                    NavigationBarItem(page == name, { page = name }, { Icon(icon, null) },
                        label = {
                            Text(when (name) {
                                "Overview" -> t(urdu, "خلاصہ", "Overview")
                                "Transactions" -> t(urdu, "ریکارڈ", "Transactions")
                                "Reports" -> t(urdu, "رپورٹس", "Reports")
                                "Wallet" -> t(urdu, "والٹ", "Wallet")
                                else -> t(urdu, "کمپنی", "Company")
                            })
                        })
                }
            }
        },
        floatingActionButton = {
            if (page == "Overview" || page == "Transactions")
                FloatingActionButton(onClick = { showAdd = true }, containerColor = Green) {
                    Icon(Icons.Default.Add, null, tint = Color.White)
                }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(16.dp)) {
            if (message.isNotBlank()) { Text(message, color = Red); Spacer(Modifier.height(8.dp)) }
            when (page) {
                "Wallet" -> WalletPage(auth, db, walletBalance, txs, urdu)
                "Transactions" -> TransactionsPage(entries, urdu) { e ->
                    scope.launch {
                        try {
                            db.collection("users").document(user.uid)
                                .collection("entries").document(e.id).delete().awaitCompat()
                        } catch (ex: Exception) { message = ex.localizedMessage ?: "" }
                    }
                }
                "Reports" -> ReportsPage(income, expense, monthExpense, budget, goal, entries, urdu) { b, g ->
                    scope.launch {
                        try {
                            db.collection("users").document(user.uid).set(
                                mapOf("monthlyBudget" to b, "savingsGoal" to g), SetOptions.merge()).awaitCompat()
                            message = t(urdu, "محفوظ ہو گیا ہے۔", "Saved successfully.")
                        } catch (ex: Exception) { message = ex.localizedMessage ?: "" }
                    }
                }
                "Company" -> CompanyPage(user.email ?: "", onLink, urdu)
                else -> OverviewPage(user.displayName ?: user.email ?: "", walletBalance,
                    income, expense, monthExpense, budget, entries, urdu) { page = "Wallet" }
            }
        }
    }

    if (showAdd) AddDialog(urdu, { showAdd = false }) { title, amount, kind, category ->
        scope.launch {
            try {
                db.collection("users").document(user.uid).collection("entries").add(
                    mapOf("title" to title, "amount" to amount, "kind" to kind,
                        "category" to category, "createdAt" to System.currentTimeMillis())).awaitCompat()
                showAdd = false
            } catch (e: Exception) { message = e.localizedMessage ?: "" }
        }
    }
}

@Composable
private fun OverviewPage(name: String, wallet: Double, income: Double, expense: Double,
    monthExpense: Double, budget: Double, entries: List<Entry>, urdu: Boolean, openWallet: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(t(urdu, "السلام علیکم، $name", "Hello, $name"),
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Navy)
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Navy)) {
            Column(Modifier.padding(20.dp)) {
                Text(t(urdu, "والٹ کا بیلنس", "Wallet Balance"), color = Color.LightGray)
                Text("Rs " + money(wallet), color = Color.White,
                    style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Button(onClick = openWallet, colors = ButtonDefaults.buttonColors(containerColor = Green)) {
                    Text(t(urdu, "والٹ کھولیں", "Open Wallet"))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) { InfoCard(t(urdu, "کل آمدن", "Total Income"), "Rs " + money(income), Green) }
            Box(Modifier.weight(1f)) { InfoCard(t(urdu, "کل خرچ", "Total Expense"), "Rs " + money(expense), Red) }
        }
        InfoCard(t(urdu, "ریکارڈ کا بیلنس", "Record Balance"), "Rs " + money(income - expense), Navy)
        InfoCard(t(urdu, "اس مہینے کا خرچ", "This Month Expense"), "Rs " + money(monthExpense), Navy)
        if (budget > 0) {
            InfoCard(t(urdu, "ماہانہ بجٹ", "Monthly Budget"),
                "Rs " + money(budget) + " • " + t(urdu, "باقی", "Remaining") + " Rs " + money(budget - monthExpense),
                if (budget >= monthExpense) Green else Red)
            LinearProgressIndicator(progress = { (monthExpense / budget).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth())
        }
        Text(t(urdu, "تازہ ریکارڈ", "Recent Transactions"), fontWeight = FontWeight.Bold, color = Navy)
        if (entries.isEmpty()) Text(t(urdu, "ابھی کوئی ریکارڈ نہیں ہے۔", "No transactions yet."), color = Color.Gray)
        entries.take(5).forEach { EntryCard(it, urdu, null) }
        Spacer(Modifier.height(70.dp))
    }
}

@Composable
private fun TransactionsPage(entries: List<Entry>, urdu: Boolean, onDelete: (Entry) -> Unit) {
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    val shown = entries.filter {
        (filter == "All" || it.kind == filter) &&
            (search.isBlank() || it.title.contains(search, true) || it.category.contains(search, true))
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(search, { search = it }, { Text(t(urdu, "تلاش کریں", "Search")) },
            Modifier.fillMaxWidth(), singleLine = true, leadingIcon = { Icon(Icons.Default.Search, null) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All" to t(urdu, "سب", "All"), "Income" to t(urdu, "آمدن", "Income"),
                "Expense" to t(urdu, "خرچ", "Expense")).forEach { (k, label) ->
                FilterChip(filter == k, { filter = k }, label = { Text(label) })
            }
        }
        if (shown.isEmpty()) Text(t(urdu, "کوئی ریکارڈ نہیں ملا۔", "No transactions found."), color = Color.Gray)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown) { EntryCard(it, urdu) { onDelete(it) } }
            item { Spacer(Modifier.height(70.dp)) }
        }
    }
}

@Composable
private fun EntryCard(e: Entry, urdu: Boolean, onDelete: (() -> Unit)?) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Row(Modifier.padding(14.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(e.title, fontWeight = FontWeight.Bold)
                Text(e.category + " • " + dateText(e.createdAt), color = Color.Gray)
                Text(if (e.kind == "Income") t(urdu, "آمدن", "Income") else t(urdu, "خرچ", "Expense"), color = Color.Gray)
            }
            Text((if (e.kind == "Income") "+ " else "- ") + "Rs " + money(e.amount),
                color = if (e.kind == "Income") Green else Red, fontWeight = FontWeight.Bold)
            if (onDelete != null) IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, null, tint = Red)
            }
        }
    }
}

@Composable
private fun ReportsPage(income: Double, expense: Double, monthExpense: Double,
    budget: Double, goal: Double, entries: List<Entry>, urdu: Boolean,
    onSave: (Double, Double) -> Unit) {
    var budgetText by remember(budget) { mutableStateOf(if (budget > 0) budget.toString() else "") }
    var goalText by remember(goal) { mutableStateOf(if (goal > 0) goal.toString() else "") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        InfoCard(t(urdu, "کل آمدن", "Total Income"), "Rs " + money(income), Green)
        InfoCard(t(urdu, "کل خرچ", "Total Expense"), "Rs " + money(expense), Red)
        InfoCard(t(urdu, "بچت", "Savings"), "Rs " + money(income - expense), Navy)
        InfoCard(t(urdu, "اس مہینے کا خرچ", "This Month Expense"), "Rs " + money(monthExpense), Navy)
        Text(t(urdu, "زمرے کے حساب سے خرچ", "Expense by Category"), fontWeight = FontWeight.Bold, color = Navy)
        entries.filter { it.kind == "Expense" }.groupBy { it.category }
            .forEach { (cat, list) -> InfoCard(cat, "Rs " + money(list.sumOf { it.amount }), Navy) }
        OutlinedTextField(budgetText, { budgetText = it.filter { c -> c.isDigit() || c == '.' } },
            { Text(t(urdu, "ماہانہ بجٹ", "Monthly Budget")) }, Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        OutlinedTextField(goalText, { goalText = it.filter { c -> c.isDigit() || c == '.' } },
            { Text(t(urdu, "بچت کا ہدف", "Savings Goal")) }, Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        Button(onClick = { onSave(budgetText.toDoubleOrNull() ?: 0.0, goalText.toDoubleOrNull() ?: 0.0) },
            Modifier.fillMaxWidth()) { Text(t(urdu, "محفوظ کریں", "Save")) }
    }
}

@Composable
private fun CompanyPage(email: String, onLink: (String) -> Unit, urdu: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        InfoCard("MoneyWise", "by Kinetix Digital PVT LTD", Navy)
        InfoCard(t(urdu, "آپ کی ای میل", "Your Email"), email, Navy)
        Button(onClick = { onLink("https://example.com") }, Modifier.fillMaxWidth()) {
            Text(t(urdu, "کمپنی کی ویب سائٹ", "Company Website"))
        }
        Text(t(urdu, "یہ ایپ آپ کی آمدن، خرچ اور والٹ کا ریکارڈ رکھتی ہے۔",
            "This app keeps your income, expense and wallet record."), color = Color.Gray)
    }
}

@Composable
private fun WalletPage(auth: FirebaseAuth, db: FirebaseFirestore, balance: Double,
    txs: List<WalletTx>, urdu: Boolean) {
    val user = auth.currentUser ?: return
    val scope = rememberCoroutineScope()
    var receiver by remember { mutableStateOf("") }
    var sendAmount by remember { mutableStateOf("") }
    var addAmount by remember { mutableStateOf("") }
    var withdrawAmount by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Navy)) {
                Column(Modifier.padding(20.dp)) {
                    Text(t(urdu, "والٹ کا بیلنس", "Wallet Balance"), color = Color.LightGray)
                    Text("Rs " + money(balance), color = Color.White,
                        style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(t(urdu, "دوسرے صارف کو رقم بھیجیں", "Send Money to User"), fontWeight = FontWeight.Bold)
                    OutlinedTextField(receiver, { receiver = it.trim() },
                        { Text(t(urdu, "دوسرے صارف کی ای میل", "Receiver Email")) },
                        Modifier.fillMaxWidth(), singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                    OutlinedTextField(sendAmount, { sendAmount = it.filter { c -> c.isDigit() || c == '.' } },
                        { Text(t(urdu, "رقم", "Amount")) }, Modifier.fillMaxWidth(), singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    Button(onClick = {
                        scope.launch {
                            busy = true; message = ""
                            try {
                                val amt = sendAmount.toDoubleOrNull()
                                    ?: error(t(urdu, "درست رقم لکھیں۔", "Enter a valid amount."))
                                require(amt > 0) { t(urdu, "رقم صفر سے زیادہ ہونی چاہیے۔", "Amount must be greater than zero.") }
                                require(receiver.isNotBlank()) { t(urdu, "دوسرے صارف کی ای میل لکھیں۔", "Enter receiver email.") }
                                require(receiver.lowercase() != (user.email ?: "").lowercase()) {
                                    t(urdu, "آپ خود کو رقم نہیں بھیج سکتے۔", "You cannot send money to yourself.")
                                }
                                if (balance <= 0.0) error(t(urdu,
                                    "آپ کا والٹ بیلنس صفر ہے، آپ رقم نہیں بھیج سکتے۔",
                                    "Your wallet balance is zero. You cannot send money."))
                                if (balance < amt) error(t(urdu,
                                    "آپ کا والٹ بیلنس کم ہے، رقم نہیں بھیجی گئی۔",
                                    "Insufficient wallet balance. Money was not sent."))
                                val found = db.collection("users")
                                    .whereEqualTo("email", receiver.lowercase())
                                    .limit(1).get().awaitCompat()
                                val other = found.documents.firstOrNull()
                                    ?: error(t(urdu, "اس ای میل کا کوئی صارف نہیں ملا۔", "No user found with this email."))
                                val now = System.currentTimeMillis()
                                val txId = UUID.randomUUID().toString()
                                db.runTransaction { tr ->
                                    val meRef = db.collection("users").document(user.uid)
                                    val otherRef = db.collection("users").document(other.id)
                                    val myBal = tr.get(meRef).getDouble("balance") ?: 0.0
                                    val otherBal = tr.get(otherRef).getDouble("balance") ?: 0.0
                                    if (myBal <= 0.0) error(t(urdu,
                                        "آپ کا والٹ بیلنس صفر ہے، آپ رقم نہیں بھیج سکتے۔",
                                        "Your wallet balance is zero. You cannot send money."))
                                    if (myBal < amt) error(t(urdu,
                                        "آپ کا والٹ بیلنس کم ہے، رقم نہیں بھیجی گئی۔",
                                        "Insufficient wallet balance. Money was not sent."))
                                    tr.update(meRef, "balance", myBal - amt)
                                    tr.update(otherRef, "balance", otherBal + amt)
                                    tr.set(meRef.collection("walletTransactions").document(txId),
                                        mapOf("type" to "Sent", "amount" to amt,
                                            "otherEmail" to receiver.lowercase(),
                                            "status" to "completed", "createdAt" to now))
                                    tr.set(otherRef.collection("walletTransactions").document(txId),
                                        mapOf("type" to "Received", "amount" to amt,
                                            "otherEmail" to (user.email ?: ""),
                                            "status" to "completed", "createdAt" to now))
                                    null
                                }.awaitCompat()
                                message = t(urdu, "رقم اسی وقت بھیج دی گئی ہے۔", "Money sent successfully.")
                                sendAmount = ""
                            } catch (e: Exception) {
                                message = e.localizedMessage ?: t(urdu, "رقم نہیں بھیجی جا سکی۔", "Money could not be sent.")
                            }
                            busy = false
                        }
                    }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(t(urdu, "رقم بھیجیں", "Send Money"))
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(t(urdu, "رقم شامل کریں یا نکالیں", "Add Cash or Withdraw"), fontWeight = FontWeight.Bold)
                    OutlinedTextField(addAmount, { addAmount = it.filter { c -> c.isDigit() || c == '.' } },
                        { Text(t(urdu, "شامل کرنے کی رقم", "Add Cash Amount")) },
                        Modifier.fillMaxWidth(), singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    Button(onClick = {
                        scope.launch {
                            busy = true; message = ""
                            try {
                                val amt = addAmount.toDoubleOrNull()
                                    ?: error(t(urdu, "درست رقم لکھیں۔", "Enter a valid amount."))
                                require(amt > 0) { t(urdu, "رقم صفر سے زیادہ ہونی چاہیے۔", "Amount must be greater than zero.") }
                                db.collection("depositRequests").add(
                                    mapOf("uid" to user.uid, "email" to (user.email ?: ""),
                                        "amount" to amt, "status" to "pending",
                                        "createdAt" to System.currentTimeMillis())).awaitCompat()
                                message = t(urdu,
                                    "رقم شامل کرنے کی درخواست بھیج دی گئی ہے۔ منظوری کے بعد بیلنس بڑھے گا۔",
                                    "Add cash request sent. Balance will increase after approval.")
                                addAmount = ""
                            } catch (e: Exception) { message = e.localizedMessage ?: "" }
                            busy = false
                        }
                    }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(t(urdu, "رقم شامل کرنے کی درخواست", "Add Cash Request"))
                    }
                    OutlinedTextField(withdrawAmount, { withdrawAmount = it.filter { c -> c.isDigit() || c == '.' } },
                        { Text(t(urdu, "نکالنے کی رقم", "Withdraw Amount")) },
                        Modifier.fillMaxWidth(), singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedButton(onClick = {
                        scope.launch {
                            busy = true; message = ""
                            try {
                                val amt = withdrawAmount.toDoubleOrNull()
                                    ?: error(t(urdu, "درست رقم لکھیں۔", "Enter a valid amount."))
                                require(amt > 0) { t(urdu, "رقم صفر سے زیادہ ہونی چاہیے۔", "Amount must be greater than zero.") }
                                if (balance <= 0.0) error(t(urdu, "آپ کا والٹ بیلنس صفر ہے۔", "Your wallet balance is zero."))
                                if (balance < amt) error(t(urdu, "آپ کا والٹ بیلنس کم ہے۔", "Insufficient wallet balance."))
                                val now = System.currentTimeMillis()
                                val req = db.collection("withdrawRequests").document()
                                db.runTransaction { tr ->
                                    val meRef = db.collection("users").document(user.uid)
                                    val myBal = tr.get(meRef).getDouble("balance") ?: 0.0
                                    if (myBal < amt) error(t(urdu, "آپ کا والٹ بیلنس کم ہے۔", "Insufficient wallet balance."))
                                    tr.update(meRef, "balance", myBal - amt)
                                    tr.set(req, mapOf("uid" to user.uid, "email" to (user.email ?: ""),
                                        "amount" to amt, "status" to "pending", "createdAt" to now))
                                    tr.set(meRef.collection("walletTransactions").document(req.id),
                                        mapOf("type" to "Withdraw", "amount" to amt, "otherEmail" to "",
                                            "status" to "pending", "createdAt" to now))
                                    null
                                }.awaitCompat()
                                message = t(urdu, "رقم نکالنے کی درخواست بھیج دی گئی ہے۔", "Withdraw request sent.")
                                withdrawAmount = ""
                            } catch (e: Exception) { message = e.localizedMessage ?: "" }
                            busy = false
                        }
                    }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(t(urdu, "رقم نکالنے کی درخواست", "Withdraw Request"))
                    }
                }
            }
        }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (message.isNotBlank()) item { Text(message, color = Green) }
        item { Text(t(urdu, "والٹ کی تاریخ", "Wallet History"), fontWeight = FontWeight.Bold, color = Navy) }
        if (txs.isEmpty()) item {
            Text(t(urdu, "ابھی والٹ کا کوئی ریکارڈ نہیں ہے۔", "No wallet transactions yet."), color = Color.Gray)
        }
        items(txs) { tx ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Row(Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(when (tx.type) {
                            "Sent" -> t(urdu, "بھیجی گئی رقم", "Money Sent")
                            "Received" -> t(urdu, "موصول شدہ رقم", "Money Received")
                            "Withdraw" -> t(urdu, "رقم نکالی گئی", "Withdraw")
                            else -> tx.type
                        } + " • " + when (tx.status) {
                            "completed" -> t(urdu, "مکمل", "Completed")
                            "pending" -> t(urdu, "زیر التواء", "Pending")
                            else -> tx.status
                        }, fontWeight = FontWeight.Bold)
                        Text(tx.otherEmail + " " + dateText(tx.createdAt), color = Color.Gray)
                    }
                    Text("Rs " + money(tx.amount), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun AddDialog(urdu: Boolean, onDismiss: () -> Unit,
    onSave: (String, Double, String, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("Expense") }
    var category by remember { mutableStateOf("Other") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(urdu, "نیا ریکارڈ شامل کریں", "Add New Transaction")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(title, { title = it }, { Text(t(urdu, "عنوان", "Title")) },
                    Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } },
                    { Text(t(urdu, "رقم", "Amount")) }, Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(kind == "Income", { kind = "Income" },
                        label = { Text(t(urdu, "آمدن", "Income")) })
                    FilterChip(kind == "Expense", { kind = "Expense" },
                        label = { Text(t(urdu, "خرچ", "Expense")) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Food", "Travel", "Bills", "Other").forEach { cat ->
                        FilterChip(category == cat, { category = cat }, label = { Text(cat) })
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val amt = amount.toDoubleOrNull() ?: 0.0
                if (title.isNotBlank() && amt > 0) onSave(title, amt, kind, category)
            }) { Text(t(urdu, "محفوظ کریں", "Save")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(t(urdu, "منسوخ کریں", "Cancel")) }
        }
    )
}

@Composable
private fun InfoCard(title: String, value: String, color: Color) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(18.dp)) {
            Text(title, color = Color.Gray)
            Text(value, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold, color = color)
        }
    }
}
