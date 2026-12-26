package com.moneywise.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import android.net.Uri
import coil.compose.AsyncImage
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale
import java.util.UUID

private val Ink = Color(0xFF17243A)
private val Green = Color(0xFF16865B)
private val Canvas = Color(0xFFF4F7FB)

class MainActivity : ComponentActivity() {
    private val auth by lazy { FirebaseAuth.getInstance() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Green,
                    secondary = Color(0xFF4D75D8),
                    background = Canvas
                )
            ) {
                MoneyWiseRoot(
                    auth = auth,
                    googleSignIn = { signInWithGoogle() },
                    onSignOut = { auth.signOut() }
                )
            }
        }
    }

    private suspend fun signInWithGoogle(): String {
        val clientId = getString(R.string.google_web_client_id)
        require(!clientId.startsWith("YOUR_")) {
            "Add your Firebase Web OAuth Client ID in strings.xml first."
        }

        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(false)
            .setNonce(nonce())
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()

        val result = CredentialManager.create(this)
            .getCredential(this, request)

        val token = GoogleIdTokenCredential
            .createFrom(result.credential.data).idToken

        auth.signInWithCredential(
            GoogleAuthProvider.getCredential(token, null)
        ).awaitResult()

        saveProfile()
        return "Signed in with Google."
    }

    private fun nonce(): String {
        val raw = UUID.randomUUID().toString()
        return MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private fun saveProfile() {
        val u = auth.currentUser ?: return

        FirebaseFirestore.getInstance()
            .collection("users")
            .document(u.uid)
            .set(
                mapOf(
                    "uid" to u.uid,
                    "name" to (u.displayName ?: ""),
                    "email" to (u.email ?: ""),
                    "emailVerified" to u.isEmailVerified,
                    "updatedAt" to System.currentTimeMillis()
                ),
                com.google.firebase.firestore.SetOptions.merge()
            )
    }
}

private data class Entry(
    val id: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val kind: String = "Expense",
    val category: String = "Other",
    val createdAt: Long = System.currentTimeMillis()
)

@Composable
private fun MoneyWiseRoot(
    auth: FirebaseAuth,
    googleSignIn: suspend () -> String,
    onSignOut: () -> Unit
) {
    var signedUser by remember { mutableStateOf(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener {
            signedUser = it.currentUser
        }

        auth.addAuthStateListener(listener)

        onDispose {
            auth.removeAuthStateListener(listener)
        }
    }

    if (signedUser == null) {
        AuthScreen(auth, googleSignIn)
    } else if (
        signedUser?.isEmailVerified == false &&
        signedUser?.providerData?.none {
            it.providerId == "google.com"
        } == true
    ) {
        VerifyScreen(auth)
    } else {
        FinanceHome(auth, onSignOut)
    }
}

@Composable
private fun AuthScreen(
    auth: FirebaseAuth,
    googleSignIn: suspend () -> String
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isRegister by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize()
            .background(Canvas)
            .verticalScroll(rememberScrollState())
            .verticalScrollStatePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color.White,
            shadowElevation = 5.dp,
            modifier = Modifier.fillMaxWidth().padding(20.dp)
        ) {
            Column(
                Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.moneywise_logo),
                    contentDescription = "MoneyWise logo",
                    modifier = Modifier.size(66.dp)
                )

                Text(
                    "MoneyWise",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Ink
                )

                Text("by Kinetix Digital PVT LTD", color = Color.Gray)

                Text(
                    if (isRegister) "Create your account" else "Welcome back",
                    style = MaterialTheme.typography.titleLarge
                )

                OutlinedTextField(
                    email,
                    { email = it },
                    label = { Text("Email address") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email
                    ),
                    singleLine = true
                )

                OutlinedTextField(
                    password,
                    { password = it },
                    label = { Text("Password (6+ characters)") },
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    ),
                    singleLine = true
                )

                Button(
                    onClick = {
                        busy = true

                        val task = if (isRegister) {
                            auth.createUserWithEmailAndPassword(
                                email.trim(), password
                            )
                        } else {
                            auth.signInWithEmailAndPassword(
                                email.trim(), password
                            )
                        }

                        task.addOnCompleteListener { result ->
                            busy = false

                            if (result.isSuccessful) {
                                if (isRegister) {
                                    auth.currentUser?.sendEmailVerification()
                                    message =
                                        "Account created. Verify your email, then sign in."
                                    auth.signOut()
                                } else if (
                                    auth.currentUser?.isEmailVerified != true
                                ) {
                                    auth.signOut()
                                    message =
                                        "Please verify your email before signing in."
                                } else {
                                    message = "Welcome to MoneyWise."
                                    saveProfileStatic(auth)
                                }
                            } else {
                                message = result.exception?.localizedMessage
                                    ?: "Authentication failed."
                            }
                        }
                    },
                    enabled = !busy &&
                        email.contains("@") &&
                        password.length >= 6,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isRegister) "Create account" else "Login")
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            message = try {
                                googleSignIn()
                            } catch (e: Exception) {
                                e.localizedMessage
                                    ?: "Google sign-in was cancelled or failed."
                            }
                            busy = false
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Image(
                        painterResource(R.drawable.google_g),
                        contentDescription = "Google",
                        modifier = Modifier.size(20.dp)
                    )

                    Spacer(Modifier.width(10.dp))
                    Text("Continue with Google", color = Ink)
                }

                TextButton(
                    onClick = {
                        isRegister = !isRegister
                        message = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (isRegister)
                            "Already have an account? Login"
                        else
                            "New here? Create account"
                    )
                }

                TextButton(
                    onClick = {
                        if (email.contains("@")) {
                            auth.sendPasswordResetEmail(email.trim())
                                .addOnCompleteListener {
                                    message = if (it.isSuccessful) {
                                        "Password reset email sent."
                                    } else {
                                        it.exception?.localizedMessage
                                            ?: "Could not send reset email."
                                    }
                                }
                        } else {
                            message = "Enter your email address first."
                        }
                    }
                ) {
                    Text("Forgot password?")
                }

                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }

                if (message.isNotBlank()) {
                    Text(
                        message,
                        color = Green,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Text(
                    "Your records are private to your signed-in account.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.Gray
                )
            }
        }
    }
}

@Composable
private fun VerifyScreen(auth: FirebaseAuth) {
    var message by remember {
        mutableStateOf("Please verify your email address to continue.")
    }

    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Default.MarkEmailRead,
            null,
            tint = Green,
            modifier = Modifier.size(54.dp)
        )

        Text("Verify your email", style = MaterialTheme.typography.headlineSmall)
        Text(auth.currentUser?.email ?: "")
        Text(message)

        Button(
            onClick = {
                auth.currentUser?.sendEmailVerification()
                message = "Verification email sent."
            }
        ) {
            Text("Resend email")
        }

        OutlinedButton(onClick = { auth.signOut() }) {
            Text("Back to login")
        }
    }
}

private fun saveProfileStatic(auth: FirebaseAuth) {
    val u = auth.currentUser ?: return

    FirebaseFirestore.getInstance()
        .collection("users")
        .document(u.uid)
        .set(
            mapOf(
                "uid" to u.uid,
                "name" to (u.displayName ?: ""),
                "email" to (u.email ?: ""),
                "emailVerified" to u.isEmailVerified,
                "updatedAt" to System.currentTimeMillis()
            ),
            com.google.firebase.firestore.SetOptions.merge()
        )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinanceHome(
    auth: FirebaseAuth,
    onSignOut: () -> Unit
) {
    val user = auth.currentUser ?: return
    val db = remember { FirebaseFirestore.getInstance() }

    var entries by remember { mutableStateOf(listOf<Entry>()) }
    var selected by remember { mutableStateOf("Overview") }
    var showAdd by remember { mutableStateOf(false) }
    var budget by remember { mutableStateOf("0") }
    var savedBudget by remember { mutableStateOf(0.0) }
    var goal by remember { mutableStateOf("") }
    var savedGoal by remember { mutableStateOf(0.0) }
    var notice by remember { mutableStateOf("") }

    DisposableEffect(user.uid) {
        val ref = db.collection("users")
            .document(user.uid)
            .collection("entries")

        val registration: ListenerRegistration =
            ref.orderBy(
                "createdAt",
                com.google.firebase.firestore.Query.Direction.DESCENDING
            ).addSnapshotListener { snapshot, error ->
                if (error != null) {
                    notice = error.localizedMessage ?: "Could not sync records."
                } else {
                    entries = snapshot?.documents?.map { d ->
                        Entry(
                            d.id,
                            d.getString("title") ?: "",
                            d.getDouble("amount") ?: 0.0,
                            d.getString("kind") ?: "Expense",
                            d.getString("category") ?: "Other",
                            d.getLong("createdAt") ?: 0L
                        )
                    } ?: emptyList()
                }
            }

        val budgetReg = db.collection("users")
            .document(user.uid)
            .addSnapshotListener { snap, _ ->
                savedBudget = snap?.getDouble("monthlyBudget") ?: 0.0
                budget = if (savedBudget == 0.0) "" else savedBudget.toString()
                savedGoal = snap?.getDouble("savingsGoal") ?: 0.0
                goal = if (savedGoal == 0.0) "" else savedGoal.toString()
            }

        onDispose {
            registration.remove()
            budgetReg.remove()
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

    val thisMonthExpenses = entries
        .filter {
            it.kind == "Expense" && it.createdAt >= monthStart
        }
        .sumOf { it.amount }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("MoneyWise", fontWeight = FontWeight.Bold)
                        Text(
                            "Personal finance",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onSignOut) {
                        Icon(Icons.Default.Logout, "Logout")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                listOf(
                    "Overview",
                    "Transactions",
                    "Reports",
                    "Wallets",
                    "Company"
                ).forEach { item ->
                    NavigationBarItem(
                        selected == item,
                        { selected = item },
                        icon = {
                            Icon(
                                when (item) {
                                    "Overview" -> Icons.Default.Home
                                    "Transactions" -> Icons.Default.ReceiptLong
                                    "Company" -> Icons.Default.Business
                                    "Reports" -> Icons.Default.BarChart
                                    else -> Icons.Default.AccountBalanceWallet
                                },
                                null
                            )
                        },
                        label = { Text(item) }
                    )
                }
            }
        },
        floatingActionButton = {
            if (selected == "Overview" || selected == "Transactions") {
                FloatingActionButton(
                    onClick = { showAdd = true },
                    containerColor = Green
                ) {
                    Icon(Icons.Default.Add, "Add record", tint = Color.White)
                }
            }
        }
    ) { pad ->
        Column(
            Modifier.fillMaxSize()
                .background(Canvas)
                .padding(pad)
                .padding(horizontal = 16.dp)
        ) {
            when (selected) {
                "Overview" -> {
                    Spacer(Modifier.height(12.dp))

                    Text(
                        "Hello, ${user.displayName?.substringBefore(" ") ?: "there"}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )

                    Text("Here is your financial snapshot.", color = Color.Gray)
                    Spacer(Modifier.height(14.dp))

                    Card(
                        colors = CardDefaults.cardColors(containerColor = Ink),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(20.dp)) {
                            Text(
                                "Net balance",
                                color = Color.White.copy(alpha = .75f)
                            )

                            Text(
                                formatMoney(balance),
                                color = Color.White,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold
                            )

                            Spacer(Modifier.height(14.dp))

                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                SummaryValue(
                                    "Income",
                                    income,
                                    Color(0xFF8EE3B8)
                                )
                                SummaryValue(
                                    "Expenses",
                                    expenses,
                                    Color(0xFFFFB4A9)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Recent transactions",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )

                    EntryList(
                        entries.take(5),
                        onDelete = { deleteEntry(db, user.uid, it) }
                    )
                }

                "Transactions" -> {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "All transactions",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )

                    EntryList(
                        entries,
                        onDelete = { deleteEntry(db, user.uid, it) }
                    )
                }

                "Reports" -> {
                    Spacer(Modifier.height(12.dp))

                    Text(
                        "Reports & budget",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )

                    SummaryCard("Total income", income)
                    SummaryCard("Total expenses", expenses)
                    SummaryCard("Net balance", balance)

                    Spacer(Modifier.height(12.dp))
                    Text("Monthly budget", fontWeight = FontWeight.Bold)

                    OutlinedTextField(
                        budget,
                        { budget = it },
                        label = { Text("Budget amount") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            val value = budget.toDoubleOrNull()

                            if (value != null && value >= 0) {
                                db.collection("users")
                                    .document(user.uid)
                                    .set(
                                        mapOf("monthlyBudget" to value),
                                        com.google.firebase.firestore.SetOptions.merge()
                                    )
                            } else {
                                notice = "Enter a valid budget amount."
                            }
                        }
                    ) {
                        Text("Save budget")
                    }

                    Text(
                        "This month used: ${
                            if (savedBudget > 0)
                                "%.1f%%".format(
                                    (thisMonthExpenses / savedBudget * 100)
                                        .coerceAtMost(999.0)
                                )
                            else
                                "Set a budget"
                        }"
                    )

                    LinearProgressIndicator(
                        progress = {
                            if (savedBudget > 0)
                                (thisMonthExpenses / savedBudget)
                                    .coerceIn(0.0, 1.0).toFloat()
                            else
                                0f
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        "Income and expense totals above cover all records; budget usage is calculated for the current month.",
                        color = Color.Gray,
                        style = MaterialTheme.typography.bodySmall
                    )

                    Spacer(Modifier.height(12.dp))
                    Text("Savings goal", fontWeight = FontWeight.Bold)

                    OutlinedTextField(
                        goal,
                        { goal = it },
                        label = { Text("Target amount") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            val value = goal.toDoubleOrNull()

                            if (value != null && value >= 0) {
                                db.collection("users")
                                    .document(user.uid)
                                    .set(
                                        mapOf("savingsGoal" to value),
                                        com.google.firebase.firestore.SetOptions.merge()
                                    )
                            } else {
                                notice = "Enter a valid savings goal."
                            }
                        }
                    ) {
                        Text("Save goal")
                    }

                    if (savedGoal > 0) {
                        Text("Savings goal target: ${formatMoney(savedGoal)}")
                    }
                }

                "Wallets" -> WalletsScreen()
                "Company" -> CompanyInformationScreen()
            }

            if (notice.isNotBlank()) {
                Text(notice, color = Green, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (showAdd) {
        AddEntryDialog(
            onDismiss = { showAdd = false },
            onSave = { title, amount, kind, category ->
                db.collection("users")
                    .document(user.uid)
                    .collection("entries")
                    .add(
                        mapOf(
                            "title" to title,
                            "amount" to amount,
                            "kind" to kind,
                            "category" to category,
                            "createdAt" to System.currentTimeMillis()
                        )
                    )
                    .addOnSuccessListener {
                        notice = "Record saved."
                    }
                    .addOnFailureListener {
                        notice = it.localizedMessage ?: "Could not save record."
                    }

                showAdd = false
            }
        )
    }
}

@Composable
private fun CompanyInformationScreen() {
    val context = LocalContext.current
    val blue = Color(0xFF168BE8)
    val companyUrl = "https://basicearnpk.web.app/kinetix.html"
    val earningsUrl = "https://basicearnpk.web.app/"
    val email = "basicearn.support@gmail.com"

    fun openLink(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Ink),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                AsyncImage(
                    model = "https://basepic.com/b7FJ6gYF.png",
                    contentDescription = "Kinetix Digital company logo",
                    modifier = Modifier.size(104.dp)
                )

                Text(
                    "KINETIX DIGITAL",
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    "PVT LTD",
                    color = Color(0xFFFACC15),
                    style = MaterialTheme.typography.labelLarge
                )

                Text(
                    "Building Digital Experiences. Creating Tomorrow.",
                    color = Color.White.copy(alpha = .82f),
                    style = MaterialTheme.typography.bodyMedium
                )

                AsyncImage(
                    model = R.drawable.moneywise_logo,
                    contentDescription = "MoneyWise app logo",
                    modifier = Modifier.size(58.dp)
                )

                Text(
                    "MoneyWise by Kinetix Digital PVT LTD",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        CompanyInfoCard(
            "About the Company",
            """Kinetix Digital PVT LTD is a technology-focused company founded by Abdul Wahab. The company focuses on useful websites, mobile applications, digital services and online platforms with simple, modern and mobile-friendly experiences.

Our mission is to build trusted digital platforms. Our vision is to grow Kinetix Digital into a strong Pakistani technology brand."""
        )

        CompanyInfoCard(
            "Our Services",
            """🌐 Web Development — business websites, company websites, landing pages and portfolios.

📱 App Development — Android apps, web apps and user-friendly application design.

💡 Digital Services — digital tools, online systems and business solutions.

⚙️ Platform Development — task platforms, user dashboards and admin systems.

🎨 UI / UX Design — website, app and mobile interface design.

🎧 Support & Management — updates, bug fixing, maintenance and user support."""
        )

        CompanyInfoCard(
            "Why Choose Kinetix Digital?",
            """🤝 Honesty and transparent information

⚡ Focus on timely work and quality

📱 Mobile-friendly solutions

🛡️ User trust and long-term relationships

💰 Affordable digital services

🇵🇰 A Pakistani technology brand"""
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Our Earnings Website",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Ink
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = "https://basepic.com/5XCnNgR2.png",
                        contentDescription = "BasicEarnPK logo",
                        modifier = Modifier.size(64.dp)
                    )

                    Spacer(Modifier.width(12.dp))

                    Column(Modifier.weight(1f)) {
                        Text(
                            "BasicEarnPK",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Green
                        )

                        Text(
                            "Online earning platform by Kinetix Digital",
                            color = Color.Gray,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Text(
                    "BasicEarnPK offers task completion, offerwall, add-your-task and referral features. Its website provides further platform and support information.",
                    color = Ink
                )

                Button(
                    onClick = { openLink(earningsUrl) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Visit BasicEarnPK Website")
                }
            }
        }

        CompanyInfoCard(
            "Our Leadership",
            """Sardar Aqeel — Managing Director (MD). Supervises daily operations, management, team coordination and decision-making.

Abdul Wahab — Founder & CEO | Web & App Developer. Focused on building digital products, websites and applications."""
        )

        CompanyInfoCard(
            "Company Registration",
            "Company registration application submitted. Official registration details will be updated after completion."
        )

        CompanyInfoCard(
            "Frequently Asked Questions",
            """What is Kinetix Digital PVT LTD?
A technology company focused on web development, app development, digital services and online platforms.

Do you develop websites for other businesses?
Yes, business websites, company websites, landing pages and portfolio websites.

Is the company registered?
The registration application has been submitted; official details will be updated after completion."""
        )

        CompanyInfoCard(
            "کینیٹکس ڈیجیٹل کے بارے میں",
            """کینیٹکس ڈیجیٹل پرائیویٹ لمیٹڈ ایک ٹیکنالوجی کمپنی ہے، جس کا مقصد جدید ویب سائٹس، موبائل ایپلیکیشنز اور قابلِ اعتماد آن لائن پلیٹ فارمز بنانا ہے۔

ہمارا مقصد ایمانداری، شفافیت اور صارف کے اعتماد کے ساتھ آگے بڑھنا ہے۔ کمپنی کی رجسٹریشن کی درخواست جمع ہو چکی ہے۔"""
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text(
                    "Connect With Us",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                Text("Kinetix Digital PVT LTD")
                Text("Email: $email", color = blue)

                Button(
                    onClick = { openLink("mailto:$email") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Email Company")
                }

                OutlinedButton(
                    onClick = { openLink("https://wa.me/923135129760") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("WhatsApp")
                }

                OutlinedButton(
                    onClick = {
                        openLink("https://www.facebook.com/share/1HZH5yYfxp/")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Facebook")
                }

                OutlinedButton(
                    onClick = { openLink(companyUrl) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Company Website")
                }
            }
        }

        Text(
            "© ${Calendar.getInstance().get(Calendar.YEAR)} Kinetix Digital PVT LTD. All Rights Reserved. • Pakistan Zindabad 🇵🇰",
            color = Color.Gray,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun CompanyInfoCard(title: String, description: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Green
            )

            Text(
                description,
                color = Ink,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun WalletsScreen() {
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painterResource(R.drawable.moneywise_logo),
                contentDescription = "MoneyWise",
                modifier = Modifier.size(48.dp)
            )

            Spacer(Modifier.width(12.dp))

            Column {
                Text(
                    "Wallets & Accounts",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    "MoneyWise by Kinetix Digital PVT LTD",
                    color = Color.Gray,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.AccountBalanceWallet,
                        contentDescription = null,
                        tint = Green,
                        modifier = Modifier.size(28.dp)
                    )

                    Spacer(Modifier.width(10.dp))

                    Text(
                        "Manual account records",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                Text(
                    "Keep track of balances you enter yourself. These are records only; MoneyWise does not access bank accounts or move funds.",
                    color = Color.Gray
                )

                listOf("Cash", "Bank account", "Mobile wallet").forEach { label ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            null,
                            tint = Green,
                            modifier = Modifier.size(18.dp)
                        )

                        Spacer(Modifier.width(10.dp))
                        Text(label, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.weight(1f))

                        Text(
                            "Manual",
                            color = Color.Gray,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFFEFF4FF)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Web3Auth configuration reference",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    "The values below are stored as project references only. Live crypto-wallet login, signing, transfers, and key handling are not enabled in this build.",
                    color = Ink
                )

                Text(
                    "Client ID",
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelMedium
                )

                Text(
                    WalletConfig.CLIENT_ID,
                    style = MaterialTheme.typography.bodySmall
                )

                Divider()

                Text(
                    "JWKS endpoint",
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelMedium
                )

                Text(
                    WalletConfig.JWKS_URL,
                    style = MaterialTheme.typography.bodySmall
                )

                Text(
                    "JWKS is a public-key set endpoint used by compatible backend token-verification flows. It is not a wallet connection URL and does not belong in place of the Client ID.",
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Text(
            "Never enter a recovery phrase, seed phrase, private key, or wallet password into MoneyWise.",
            color = Color(0xFF9A3F32),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun SummaryValue(
    label: String,
    amount: Double,
    tint: Color
) {
    Column {
        Text(label, color = Color.White.copy(alpha = .7f))
        Text(formatMoney(amount), color = tint, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SummaryCard(label: String, amount: Double) {
    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(
            Modifier.padding(16.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label)
            Text(formatMoney(amount), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun EntryList(
    entries: List<Entry>,
    onDelete: (String) -> Unit
) {
    if (entries.isEmpty()) {
        Box(
            Modifier.fillMaxWidth().padding(28.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "No records yet. Tap + to add your first record.",
                color = Color.Gray
            )
        }
    } else {
        LazyColumn(
            contentPadding = PaddingValues(bottom = 90.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            items(entries, key = { it.id }) { entry ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (entry.kind == "Income")
                                Color(0xFFE2F5EC)
                            else
                                Color(0xFFFFE9E5)
                        ) {
                            Icon(
                                if (entry.kind == "Income")
                                    Icons.Default.ArrowDownward
                                else
                                    Icons.Default.ArrowUpward,
                                null,
                                tint = if (entry.kind == "Income")
                                    Green
                                else
                                    Color(0xFFC64C3D),
                                modifier = Modifier.padding(9.dp)
                            )
                        }

                        Spacer(Modifier.width(12.dp))

                        Column(Modifier.weight(1f)) {
                            Text(entry.title, fontWeight = FontWeight.SemiBold)

                            Text(
                                "${entry.category} • ${
                                    SimpleDateFormat(
                                        "dd MMM yyyy",
                                        Locale.getDefault()
                                    ).format(Date(entry.createdAt))
                                }",
                                color = Color.Gray,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "${if (entry.kind == "Income") "+" else "−"}${formatMoney(entry.amount)}",
                                color = if (entry.kind == "Income")
                                    Green
                                else
                                    Color(0xFFC64C3D),
                                fontWeight = FontWeight.Bold
                            )

                            TextButton(
                                onClick = { onDelete(entry.id) },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text(
                                    "Delete",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddEntryDialog(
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
        title = { Text("Add transaction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = kind == "Income",
                        onClick = {
                            kind = "Income"
                            category = "Salary"
                        },
                        label = { Text("Income") }
                    )

                    FilterChip(
                        selected = kind == "Expense",
                        onClick = {
                            kind = "Expense"
                            category = "Food"
                        },
                        label = { Text("Expense") }
                    )
                }

                OutlinedTextField(
                    title,
                    { title = it },
                    label = { Text("Description") },
                    singleLine = true
                )

                OutlinedTextField(
                    amount,
                    { amount = it },
                    label = { Text("Amount") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal
                    ),
                    singleLine = true
                )

                Text(
                    "Category",
                    style = MaterialTheme.typography.labelMedium
                )

                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    categories.take(4).forEach { c ->
                        FilterChip(
                            category == c,
                            { category = c },
                            label = { Text(c) }
                        )
                    }
                }

                if (categories.size > 4) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        categories.drop(4).forEach { c ->
                            FilterChip(
                                category == c,
                                { category = c },
                                label = { Text(c) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    amount.toDoubleOrNull()
                        ?.takeIf { it > 0 }
                        ?.let {
                            onSave(
                                title.ifBlank { category },
                                it,
                                kind,
                                category
                            )
                        }
                },
                enabled = amount.toDoubleOrNull()?.let { it > 0 } == true
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun deleteEntry(
    db: FirebaseFirestore,
    uid: String,
    id: String
) {
    db.collection("users")
        .document(uid)
        .collection("entries")
        .document(id)
        .delete()
}

private fun formatMoney(value: Double) =
    "PKR " + String.format(Locale.US, "%,.2f", value)

private fun Modifier.verticalScrollStatePadding(): Modifier =
    this.then(Modifier.padding(horizontal = 8.dp))
