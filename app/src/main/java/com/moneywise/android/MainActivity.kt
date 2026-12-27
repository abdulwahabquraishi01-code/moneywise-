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
                          
