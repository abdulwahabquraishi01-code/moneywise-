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
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.launch
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

private val MwNavy = Color(0xFF17243A)
private val MwGreen = Color(0xFF16865B)
private val MwBackground = Color(0xFFF4F7FB)
private val MwRed = Color(0xFFC64C3D)

class MainActivity : ComponentActivity() {
    private val firebaseAuth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val colors = lightColorScheme(
                primary = MwGreen,
                secondary = Color(0xFF4D75D8),
                background = MwBackground,
                surface = Color.White
            )
            MaterialTheme(colorScheme = colors) {
                MoneyWiseApp(
                    auth = firebaseAuth,
                    onGoogleSignIn = { googleSignIn() },
                    onOpenLink = { url -> openExternalLink(url) }
                )
            }
        }
    }

    private suspend fun googleSignIn(): String {
        val webClientId = getString(R.string.google_web_client_id)
        require(webClientId.isNotBlank() && !webClientId.startsWith("YOUR_")) {
            "strings.xml میں Google Web Client ID درست درج کریں۔"
        }

        val rawNonce = UUID.randomUUID().toString()
        val hashedNonce = MessageDigest.getInstance("SHA-256")
            .digest(rawNonce.toByteArray())
            .joinToString("") { "%02x".format(it) }

        val googleOption = GetGoogleIdOption.Builder()
            .setServerClientId(webClientId)
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .setNonce(hashedNonce)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleOption)
            .build()

        val result = CredentialManager.create(this)
            .getCredential(this, request)

        val credential = result.credential
        if (credential !is CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            error("Google کی درست سائن اِن معلومات موصول نہیں ہوئیں۔")
        }

        val googleToken = GoogleIdTokenCredential
            .createFrom(credential.data).idToken

        firebaseAuth.signInWithCredential(
            GoogleAuthProvider.getCredential(googleToken, null)
        ).awaitCompat()

        saveUserProfile()
        return "Google کے ذریعے سائن اِن کامیاب ہو گیا۔"
    }

    private suspend fun saveUserProfile() {
        val user = firebaseAuth.currentUser ?: return
        FirebaseFirestore.getInstance()
            .collection("users")
            .document(user.uid)
            .set(
                mapOf(
                    "uid" to user.uid,
                    "name" to (user.displayName ?: ""),
                    "email" to (user.email ?: ""),
                    "emailVerified" to user.isEmailVerified,
                    "updatedAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            ).awaitCompat()
    }

    private fun openExternalLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            // اگر فون پر لنک کھولنے والی ایپ موجود نہ ہو تو ایپ بند نہیں ہوگی۔
        }
    }
}

private data class MwEntry(
    val id: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val kind: String = "Expense",
    val category: String = "Other",
    val createdAt: Long = System.currentTimeMillis()
)

@Composable
private fun MoneyWiseApp(
    auth: FirebaseAuth,
    onGoogleSignIn: suspend () -> String,
    onOpenLink: (String) -> Unit
) {
    var currentUser by remember { mutableStateOf(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { currentUser = it.currentUser }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    when {
        currentUser == null -> MwAuthScreen(auth, onGoogleSignIn)
        currentUser?.isEmailVerified == false &&
            currentUser?.providerData?.none { it.providerId == "google.com" } == true ->
            MwVerifyScreen(auth)
        else -> MwHomeScreen(auth, onOpenLink)
    }
}

@Composable
private fun MwAuthScreen(
    auth: FirebaseAuth,
    onGoogleSignIn: suspend () -> String
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var registerMode by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxSize()
            .background(MwBackground)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 5.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                Surface(
                    modifier = Modifier.size(64.dp),
                    shape = CircleShape,
                    color = MwGreen
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.AccountBalanceWallet,
                            contentDescription = "MoneyWise",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
                Text("MoneyWise", style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold, color = MwNavy)
                Text("by Kinetix Digital PVT LTD", color = Color.Gray)
                Text(
                    if (registerMode) "نیا اکاؤنٹ بنائیں" else "اپنے اکاؤنٹ میں داخل ہوں",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it.trim() },
                    label = { Text("ای میل ایڈریس") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("پاس ورڈ (کم از کم 6 حروف)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                Button(
                    onClick = {
                        busy = true
                        message = ""
                        scope.launch {
                            try {
                                if (registerMode) {
                                    auth.createUserWithEmailAndPassword(email, password).awaitCompat()
                                    auth.currentUser?.sendEmailVerification()?.awaitCompat()
                                    auth.signOut()
                                    message = "اکاؤنٹ بن گیا ہے۔ لاگ اِن سے پہلے ای میل ویریفائی کریں۔"
                                } else {
                                    auth.signInWithEmailAndPassword(email, password).awaitCompat()
                                    if (auth.currentUser?.isEmailVerified != true) {
                                        auth.currentUser?.sendEmailVerification()?.awaitCompat()
                                        auth.signOut()
                                        message = "براہِ کرم پہلے اپنی ای میل ویریفائی کریں۔"
                                    } else {
                                        saveMwProfile(auth)
                                        message = "لاگ اِن کامیاب۔"
                                    }
                                }
                            } catch (e: Exception) {
                                message = e.localizedMessage ?: "عمل مکمل نہیں ہو سکا۔"
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy && email.contains("@") && password.length >= 6,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (registerMode) "اکاؤنٹ بنائیں" else "لاگ اِن")
                }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            message = try {
                                onGoogleSignIn()
                            } catch (e: Exception) {
                                e.localizedMessage ?: "Google سائن اِن مکمل نہیں ہو سکا۔"
                            }
                            busy = false
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AccountCircle, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Google کے ذریعے جاری رکھیں")
                }
                TextButton(
                    onClick = {
                        registerMode = !registerMode
                        message = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (registerMode) "پہلے سے اکاؤنٹ ہے؟ لاگ اِن" else "نیا اکاؤنٹ بنائیں")
                }
                TextButton(
                    onClick = {
                        if (email.contains("@")) {
                            busy = true
                            auth.sendPasswordResetEmail(email)
                                .addOnCompleteListener {
                                    busy = false
                                    message = if (it.isSuccessful) {
                                        "پاس ورڈ ری سیٹ ای میل بھیج دی گئی ہے۔"
                                    } else {
                                        it.exception?.localizedMessage ?: "ای میل نہیں بھیجی جا سکی۔"
                                    }
                                }
                        } else message = "پہلے درست ای میل درج کریں۔"
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("پاس ورڈ بھول گئے؟") }

                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (message.isNotBlank()) Text(message, color = MwGreen)
                Text(
                    "آپ کا مالی ریکارڈ آپ کے سائن اِن اکاؤنٹ کے ساتھ محفوظ ہوتا ہے۔",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray
                )
            }
        }
    }
}

@Composable
private fun MwVerifyScreen(auth: FirebaseAuth) {
    var message by remember {
        mutableStateOf("جاری رکھنے کے لیے اپنی ای میل ویریفائی کریں۔")
    }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.MarkEmailRead, null, tint = MwGreen, modifier = Modifier.size(58.dp))
        Spacer(Modifier.height(12.dp))
        Text("ای میل ویریفکیشن", style = MaterialTheme.typography.headlineSmall)
        Text(auth.currentUser?.email.orEmpty())
        Text(message)
        Button(onClick = {
            scope.launch {
                try {
                    auth.currentUser?.sendEmailVerification()?.awaitCompat()
                    message = "ویریفکیشن ای میل دوبارہ بھیج دی گئی ہے۔"
                } catch (e: Exception) {
                    message = e.localizedMessage ?: "ای میل نہیں بھیجی جا سکی۔"
                }
            }
        }) { Text("ویریفکیشن ای میل دوبارہ بھیجیں") }
        OutlinedButton(onClick = { auth.signOut() }) { Text("واپس لاگ اِن") }
    }
}

private suspend fun saveMwProfile(auth: FirebaseAuth) {
    val user = auth.currentUser ?: return
    FirebaseFirestore.getInstance().collection("users").document(user.uid)
        .set(
            mapOf(
                "uid" to user.uid,
                "name" to (user.displayName ?: ""),
                "email" to (user.email ?: ""),
                "emailVerified" to user.isEmailVerified,
                "updatedAt" to System.currentTimeMillis()
            ),
            SetOptions.merge()
        ).awaitCompat()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MwHomeScreen(
    auth: FirebaseAuth,
    onOpenLink: (String) -> Unit
) {
    val user = auth.currentUser ?: return
    val db = remember { FirebaseFirestore.getInstance() }
    val scope = rememberCoroutineScope()

    var entries by remember { mutableStateOf(emptyList<MwEntry>()) }
    var page by remember { mutableStateOf("Overview") }
    var showAdd by remember { mutableStateOf(false) }
    var monthlyBudget by remember { mutableStateOf(0.0) }
    var savingsGoal by remember { mutableStateOf(0.0) }
    var budgetInput by remember { mutableStateOf("") }
    var goalInput by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    DisposableEffect(user.uid) {
        val entriesListener: ListenerRegistration = db.collection("users")
            .document(user.uid).collection("entries")
            .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    message = error.localizedMessage ?: "ریکارڈ لوڈ نہیں ہو سکا۔"
                } else {
                    entries = snapshot?.documents?.map { doc ->
                        MwEntry(
                            id = doc.id,
                            title = doc.getString("title") ?: "",
                            amount = doc.getDouble("amount") ?: 0.0,
                            kind = doc.getString("kind") ?: "Expense",
                            category = doc.getString("category") ?: "Other",
                            createdAt = doc.getLong("createdAt") ?: 0L
                        )
                    } ?: emptyList()
                }
            }

        val profileListener = db.collection("users").document(user.uid)
            .addSnapshotListener { snapshot, _ ->
                monthlyBudget = snapshot?.getDouble("monthlyBudget") ?: 0.0
                savingsGoal = snapshot?.getDouble("savingsGoal") ?: 0.0
                budgetInput = if (monthlyBudget > 0) monthlyBudget.toString() else ""
                goalInput = if (savingsGoal > 0) savingsGoal.toString() else ""
            }

        onDispose {
            entriesListener.remove()
            profileListener.remove()
        }
    }

    val income = entries.filter { it.kind == "Income" }.sumOf { it.amount }
    val expenses = entries.filter { it.kind == "Expense" }.sumOf { it.amount }
    val balance = income - expenses
    val monthStart = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val currentMonthExpense = entries.filter {
        it.kind == "Expense" && it.createdAt >= monthStart
    }.sumOf { it.amount }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("MoneyWise", fontWeight = FontWeight.Bold)
                        Text("ذاتی مالیاتی ریکارڈ", style = MaterialTheme.typography.labelSmall)
                    }
                },
                actions = {
                    IconButton(onClick = { auth.signOut() }) {
                        Icon(Icons.Default.Logout, contentDescription = "لاگ آؤٹ")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                val pages = listOf(
                    "Overview" to Icons.Default.Home,
                    "Transactions" to Icons.Default.ReceiptLong,
                    "Reports" to Icons.Default.BarChart,
                    "Wallets" to Icons.Default.AccountBalanceWallet,
                    "Company" to Icons.Default.Business
                )
                pages.forEach { (name, icon) ->
                    NavigationBarItem(
                        selected = page == name,
                        onClick = { page = name },
                        icon = { Icon(icon, contentDescription = name) },
                        label = {
                            Text(
                                when (name) {
                                    "Overview" -> "خلاصہ"
                                    "Transactions" -> "ریکارڈ"
                                    "Reports" -> "رپورٹس"
                                    "Wallets" -> "والٹس"
                                    else -> "کمپنی"
                                }
                            )
                        }
                    )
                }
            }
        },
        floatingActionButton = {
            if (page == "Overview" || page == "Transactions") {
                FloatingActionButton(onClick = { showAdd = true }) {
                    Icon(Icons.Default.Add, contentDescription = "نیا ریکارڈ")
                }
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().background(MwBackground)
                .padding(padding).padding(horizontal = 14.dp)
        ) {
            if (message.isNotBlank()) {
                Text(message, color = MwRed, style = MaterialTheme.typography.bodySmall)
            }
            when (page) {
                "Overview" -> MwOverview(
                    income, expenses, balance, currentMonthExpense,
                    monthlyBudget, savingsGoal, budgetInput, goalInput,
                    onBudgetChange = { budgetInput = it },
                    onGoalChange = { goalInput = it },
                    onSaveTargets = {
                        val budgetValue = budgetInput.toDoubleOrNull()
                        val goalValue = goalInput.toDoubleOrNull()
                        if ((budgetValue == null || budgetValue >= 0) &&
                            (goalValue == null || goalValue >= 0)
                        ) {
                            scope.launch {
                                try {
                                    db.collection("users").document(user.uid).set(
                                        mapOf(
                                            "monthlyBudget" to (budgetValue ?: 0.0),
                                            "savingsGoal" to (goalValue ?: 0.0),
                                            "updatedAt" to System.currentTimeMillis()
                                        ), SetOptions.merge()
                                    ).awaitCompat()
                                    message = "بجٹ اور سیونگ گول محفوظ ہو گئے۔"
                                } catch (e: Exception) {
                                    message = e.localizedMessage ?: "محفوظ نہیں ہو سکا۔"
                                }
                            }
                        } else message = "درست رقم درج کریں۔"
                    },
                    recentEntries = entries.take(5),
                    onDelete = { id -> deleteMwEntry(db, user.uid, id) }
                )
                "Transactions" -> MwTransactions(entries) { id ->
                    deleteMwEntry(db, user.uid, id)
                }
                "Reports" -> MwReports(income, expenses, currentMonthExpense, entries.size)
                "Wallets" -> MwWallets()
                else -> MwCompany(onOpenLink)
            }
        }
    }

    if (showAdd) {
        MwAddEntryDialog(
            onDismiss = { showAdd = false },
            onSave = { title, amount, kind, category ->
                scope.launch {
                    try {
                        db.collection("users").document(user.uid)
                            .collection("entries")
                            .add(
                                mapOf(
                                    "title" to title,
                                    "amount" to amount,
                                    "kind" to kind,
                                    "category" to category,
                                    "createdAt" to System.currentTimeMillis()
                                )
                            ).awaitCompat()
                        showAdd = false
                        message = "ریکارڈ محفوظ ہو گیا۔"
                    } catch (e: Exception) {
                        message = e.localizedMessage ?: "ریکارڈ محفوظ نہیں ہو سکا۔"
                    }
                }
            }
        )
    }
}

@Composable
private fun MwOverview(
    income: Double,
    expenses: Double,
    balance: Double,
    monthExpense: Double,
    budget: Double,
    goal: Double,
    budgetInput: String,
    goalInput: String,
    onBudgetChange: (String) -> Unit,
    onGoalChange: (String) -> Unit,
    onSaveTargets: () -> Unit,
    recentEntries: List<MwEntry>,
    onDelete: (String) -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("آپ کا مالی خلاصہ", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold, color = MwNavy)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MwMetricCard("موجودہ بیلنس", balance, Modifier.weight(1f))
            MwMetricCard("کل آمدنی", income, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MwMetricCard("کل اخراجات", expenses, Modifier.weight(1f))
            MwMetricCard("اس ماہ کے اخراجات", monthExpense, Modifier.weight(1f))
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("بجٹ اور بچت کا ہدف", fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
                Text("موجودہ ماہانہ بجٹ: ${mwMoney(budget)}")
                Text("بچت کا ہدف: ${mwMoney(goal)}")
                OutlinedTextField(
                    value = budgetInput, onValueChange = onBudgetChange,
                    label = { Text("ماہانہ بجٹ (PKR)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                OutlinedTextField(
                    value = goalInput, onValueChange = onGoalChange,
                    label = { Text("بچت کا ہدف (PKR)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Button(onClick = onSaveTargets, modifier = Modifier.fillMaxWidth()) {
                    Text("محفوظ کریں")
                }
            }
        }
        Text("حالیہ ریکارڈ", style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold)
        if (recentEntries.isEmpty()) {
            Text("ابھی کوئی ریکارڈ موجود نہیں۔ + بٹن سے نیا ریکارڈ شامل کریں۔",
                color = Color.Gray)
        } else {
            recentEntries.forEach { MwEntryRow(it, onDelete) }
        }
    }
}

@Composable
private fun MwMetricCard(label: String, amount: Double, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, color = Color.Gray, style = MaterialTheme.typography.bodySmall)
            Text(mwMoney(amount), fontWeight = FontWeight.Bold,
                color = MwGreen, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun MwTransactions(entries: List<MwEntry>, onDelete: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(top = 12.dp)) {
        Text("تمام مالی ریکارڈ", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold)
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("ابھی کوئی ریکارڈ موجود نہیں۔")
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(top = 12.dp, bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(entries, key = { it.id }) { entry -> MwEntryRow(entry, onDelete) }
            }
        }
    }
}

@Composable
private fun MwEntryRow(entry: MwEntry, onDelete: (String) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = if (entry.kind == "Income") Color(0xFFE2F5EC) else Color(0xFFFFE9E5)
            ) {
                Icon(
                    if (entry.kind == "Income") Icons.Default.ArrowDownward
                    else Icons.Default.ArrowUpward,
                    contentDescription = null,
                    tint = if (entry.kind == "Income") MwGreen else MwRed,
                    modifier = Modifier.padding(9.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(entry.title, fontWeight = FontWeight.SemiBold)
                Text(
                    "${entry.category} • ${SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(entry.createdAt))}",
                    color = Color.Gray, style = MaterialTheme.typography.labelSmall
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "${if (entry.kind == "Income") "+" else "−"}${mwMoney(entry.amount)}",
                    color = if (entry.kind == "Income") MwGreen else MwRed,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = { onDelete(entry.id) },
                    contentPadding = PaddingValues(0.dp)) {
                    Text("حذف", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun MwReports(
    income: Double,
    expenses: Double,
    monthExpense: Double,
    count: Int
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("مالی رپورٹس", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold)
        MwReportLine("کل آمدنی", income)
        MwReportLine("کل اخراجات", expenses)
        MwReportLine("اس ماہ کے اخراجات", monthExpense)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("ریکارڈز کی تعداد", color = Color.Gray)
                Text(count.toString(), style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold, color = MwGreen)
            }
        }
        Text("یہ رپورٹ آپ کے MoneyWise میں درج کردہ ریکارڈز کی بنیاد پر ہے۔",
            color = Color.Gray, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun MwReportLine(label: String, amount: Double) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label)
            Text(mwMoney(amount), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun MwWallets() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("والٹس اور اکاؤنٹس", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.AccountBalanceWallet, null, tint = MwGreen,
                    modifier = Modifier.size(32.dp))
                Text("دستی اکاؤنٹ ریکارڈ", fontWeight = FontWeight.Bold)
                Text(
                    "یہاں Cash، Bank Account اور Mobile Wallet کی معلومات آپ خود درج یا نوٹ کر سکتے ہیں۔ یہ ایپ کسی بینک اکاؤنٹ تک رسائی حاصل نہیں کرتی اور رقم منتقل نہیں کرتی۔"
                )
                listOf("Cash", "Bank Account", "Mobile Wallet").forEach {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = MwGreen)
                        Spacer(Modifier.width(8.dp))
                        Text(it)
                        Spacer(Modifier.weight(1f))
                        Text("دستی", color = Color.Gray)
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Web3Auth حوالہ جاتی معلومات", fontWeight = FontWeight.Bold)
                Text(
                    "اس ورژن میں Web3Auth کے ذریعے حقیقی کرپٹو والٹ کنکشن، ٹرانسفر یا پرائیویٹ کی مینجمنٹ فعال نہیں ہے۔"
                )
                Text("Client ID: ${WalletConfig.CLIENT_ID}", style = MaterialTheme.typography.bodySmall)
                Text("JWKS: ${WalletConfig.JWKS_URL}", style = MaterialTheme.typography.bodySmall)
                Text(
                    "اپنی Seed Phrase، Recovery Phrase یا Private Key اس ایپ میں کبھی درج نہ کریں۔",
                    color = MwRed, style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun MwCompany(onOpenLink: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Kinetix Digital PVT LTD", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold, color = MwNavy)
        Text("MoneyWise — ایک ذاتی مالیاتی ریکارڈ ایپ")
        MwCompanyCard(
            "کمپنی کا تعارف",
            "Kinetix Digital PVT LTD ویب ڈویلپمنٹ، ایپ ڈویلپمنٹ اور ڈیجیٹل سروسز پر کام کرنے والی ٹیکنالوجی کمپنی ہے۔"
        )
        MwCompanyCard(
            "قیادت",
            "Sardar Aqeel — Managing Director (MD)\nAbdul Wahab — Founder & CEO | Web & App Developer"
        )
        MwCompanyCard(
            "کمپنی رجسٹریشن",
            "کمپنی رجسٹریشن کی درخواست جمع کرائی گئی ہے۔ باضابطہ رجسٹریشن کی تفصیلات مکمل ہونے کے بعد اپ ڈیٹ کی جائیں گی۔"
        )
        MwCompanyCard(
            "MoneyWise کے بارے میں",
            "MoneyWise آپ کو اپنی آمدنی، اخراجات، بجٹ اور بچت کے اہداف کا ریکارڈ رکھنے میں مدد دیتی ہے۔"
        )
        Button(onClick = { onOpenLink("https://basicearnpk.web.app/") },
            modifier = Modifier.fillMaxWidth()) {
            Text("BasicEarnPK ویب سائٹ")
        }
        OutlinedButton(onClick = { onOpenLink("mailto:abdulwahabquraishi01@gmail.com") },
            modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Email, null)
            Spacer(Modifier.width(8.dp))
            Text("کمپنی سے رابطہ")
        }
        OutlinedButton(onClick = { onOpenLink("https://wa.me/923135129760") },
            modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Chat, null)
            Spacer(Modifier.width(8.dp))
            Text("WhatsApp")
        }
        Text(
            "© ${Calendar.getInstance().get(Calendar.YEAR)} Kinetix Digital PVT LTD. All Rights Reserved.",
            color = Color.Gray, style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun MwCompanyCard(title: String, body: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = MwGreen)
            Text(body)
        }
    }
}

@Composable
private fun MwAddEntryDialog(
    onDismiss: () -> Unit,
    onSave: (String, Double, String, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("Expense") }
    var category by remember { mutableStateOf("Food") }

    val categories = if (kind == "Income") {
        listOf("Salary", "Business", "Gift", "Other")
    } else {
        listOf("Food", "Transport", "Bills", "Shopping", "Health", "Education", "Other")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("نیا مالی ریکارڈ") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = kind == "Income",
                        onClick = { kind = "Income"; category = "Salary" },
                        label = { Text("آمدنی") }
                    )
                    FilterChip(
                        selected = kind == "Expense",
                        onClick = { kind = "Expense"; category = "Food" },
                        label = { Text("اخراجات") }
                    )
                }
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    label = { Text("تفصیل") }, singleLine = true
                )
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it },
                    label = { Text("رقم (PKR)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                Text("کیٹیگری")
                categories.chunked(4).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        rowItems.forEach { item ->
                            FilterChip(
                                selected = category == item,
                                onClick = { category = item },
                                label = { Text(item) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = amount.toDoubleOrNull()
                    if (value != null && value > 0) {
                        onSave(title.ifBlank { category }, value, kind, category)
                    }
                },
                enabled = amount.toDoubleOrNull()?.let { it > 0 } == true
            ) { Text("محفوظ کریں") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("منسوخ") }
        }
    )
}

private fun deleteMwEntry(db: FirebaseFirestore, uid: String, id: String) {
    db.collection("users").document(uid).collection("entries").document(id).delete()
}

private fun mwMoney(value: Double): String =
    "PKR " + String.format(Locale.US, "%,.2f", value)


/**
 * Google Play Services Task کے لیے coroutine bridge۔
 * اس سے الگ kotlinx-coroutines-play-services dependency کی ضرورت نہیں رہتی۔
 */
private suspend fun <T> Task<T>.awaitCompat(): T =
    suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            if (!continuation.isActive) return@addOnCompleteListener
            if (task.isSuccessful) {
                @Suppress("UNCHECKED_CAST")
                continuation.resume(task.result as T)
            } else {
                continuation.resumeWithException(
                    task.exception ?: IllegalStateException("درخواست مکمل نہیں ہو سکی۔")
                )
            }
        }
    }
