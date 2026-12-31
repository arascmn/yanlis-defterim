package tr.yanlisdefterim

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val licenseDocuments = linkedMapOf(
    "Üçüncü taraf bildirimleri" to "THIRD-PARTY-NOTICES.txt",
    "Public Sans · SIL Open Font License" to "Public-Sans-OFL.txt",
    "Apache License 2.0" to "Apache-2.0.txt",
    "Java desugaring · GPL ve Classpath istisnası" to "desugar-jdk-libs-LICENSE.txt",
    "Java desugaring · Ek lisans bilgileri" to "desugar-jdk-libs-ADDITIONAL-LICENSE-INFO.txt",
)

@Composable
internal fun OpenSourceLicenses() {
    var open by rememberSaveable { mutableStateOf(false) }
    var document by rememberSaveable { mutableStateOf<String?>(null) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("Açık kaynak lisansları") }
    if (!open) return

    val title = document
    val assets = LocalContext.current.assets
    val body = remember(assets, title) {
        licenseDocuments[title]?.let { path -> assets.open("licenses/$path").bufferedReader().use { it.readText() } }
    }
    ExamFormPanel(
        title ?: "Açık kaynak lisansları",
        busy = false,
        onClose = { if (title == null) open = false else document = null },
        closeLabel = if (title == null) "Kapat" else "Geri",
    ) {
        if (body == null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                licenseDocuments.keys.forEach { name ->
                    OutlinedButton(onClick = { document = name }, modifier = Modifier.fillMaxWidth()) { Text(name) }
                }
            }
        } else {
            Text(body)
        }
    }
}
