package com.qxintelligence

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { QxApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QxApp() {
    var chartImage by remember { mutableStateOf<Uri?>(null) }
    var status by remember { mutableStateOf("Choose a chart screenshot to begin.") }
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        chartImage = uri
        status = if (uri != null) "Screenshot selected. Analysis engine is not connected yet."
                 else "No image selected."
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold(
            topBar = {
                TopAppBar(title = { Text("QX Intelligence") })
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Chart workspace", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Screenshot-based chart review with historical tracking planned.",
                    style = MaterialTheme.typography.bodyMedium
                )
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Chart screenshot", style = MaterialTheme.typography.titleMedium)
                        Text(if (chartImage == null) "No screenshot selected" else "Screenshot ready")
                        Button(onClick = { picker.launch("image/*") }) {
                            Text("Choose screenshot")
                        }
                    }
                }
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Analysis status", style = MaterialTheme.typography.titleMedium)
                        Text(status)
                        Text(
                            "Predictions are not available in this starter build. No trade signal or guaranteed outcome is provided.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Text("Planned modules", style = MaterialTheme.typography.titleMedium)
                Text("• Screenshot chart analysis\n• Legitimate external market data\n• Two-model comparison\n• Prediction estimates and confidence\n• Historical result tracking")
                Text(
                    "Risk notice: binary-options trading is high risk. Treat any future model output as an estimate, not financial advice or a guarantee.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
