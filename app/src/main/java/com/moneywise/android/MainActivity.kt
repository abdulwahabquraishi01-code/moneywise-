package com.moneywise.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF10231D)
private val Green = Color(0xFF147D57)
private val Pale = Color(0xFFF3F7F4)
private val Muted = Color(0xFF73827A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MoneyWiseApp() }
    }
}

@Composable
fun MoneyWiseApp() {
    var selectedTab by remember { mutableIntStateOf(0) }

    MaterialTheme {
        Scaffold(
            containerColor = Pale,
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                        label = { Text("Home") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Insights, contentDescription = "Insights") },
                        label = { Text("Insights") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                        label = { Text("Settings") }
                    )
                }
            }
        ) { padding ->
            when (selectedTab) {
                0 -> HomeScreen(Modifier.padding(padding))
                1 -> InfoScreen("Insights", "Your spending insights will appear here.")
                else -> InfoScreen("Settings", "App preferences and profile settings.")
            }
        }
    }
}

@Composable
private fun HomeScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Good day", color = Muted, fontSize = 14.sp)
                Text("MoneyWise", color = Ink, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            }
            Surface(shape = CircleShape, color = Color.White, modifier = Modifier.size(46.dp)) {
                Icon(
                    Icons.Default.AccountBalanceWallet,
                    contentDescription = "MoneyWise",
                    tint = Green,
                    modifier = Modifier.padding(11.dp)
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = Ink),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(22.dp)) {
                Text("DEMO TOTAL", color = Color(0xFFB9C9C0), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text("PKR 25,000.00", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text("Sample data only · Not connected to a bank or wallet", color = Color(0xFFB9C9C0), fontSize = 11.sp)
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DemoAction("Add", Icons.Default.Add, Modifier.weight(1f))
                    DemoAction("Income", Icons.Default.ArrowDownward, Modifier.weight(1f))
                    DemoAction("Expense", Icons.Default.ArrowUpward, Modifier.weight(1f))
                }
            }
        }

        Text("Overview", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SummaryCard("Income", "PKR 32,000", Color(0xFFE5F4EC), Modifier.weight(1f))
            SummaryCard("Expenses", "PKR 7,000", Color(0xFFFFF0E8), Modifier.weight(1f))
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Recent activity", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("Demo", color = Green, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        ActivityRow("Monthly allowance", "Sample income entry", "+ PKR 32,000", Green)
        ActivityRow("Study supplies", "Sample expense entry", "- PKR 2,000", Ink)
        ActivityRow("Transport", "Sample expense entry", "- PKR 5,000", Ink)
    }
}

@Composable
private fun DemoAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier) {
    Surface(modifier = modifier, color = Color(0xFF263D34), shape = RoundedCornerShape(14.dp)) {
        Column(
            modifier = Modifier.padding(vertical = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(19.dp))
            Spacer(Modifier.height(4.dp))
            Text(label, color = Color.White, fontSize = 11.sp)
        }
    }
}

@Composable
private fun SummaryCard(title: String, amount: String, tint: Color, modifier: Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(7.dp))
            Text(amount, color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Spacer(Modifier.height(10.dp))
            Surface(color = tint, shape = RoundedCornerShape(20.dp)) {
                Text("Example", modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp), color = Ink, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun ActivityRow(title: String, subtitle: String, amount: String, amountColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(15.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(color = Pale, shape = CircleShape, modifier = Modifier.size(38.dp)) {
            Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = Green, modifier = Modifier.padding(10.dp))
        }
        Column(Modifier.weight(1f).padding(start = 11.dp)) {
            Text(title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
        Text(amount, color = amountColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
private fun InfoScreen(title: String, message: String) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text(message, color = Muted)
        Spacer(Modifier.height(18.dp))
        Text("MoneyWise learning prototype", color = Green, fontSize = 12.sp)
    }
}
