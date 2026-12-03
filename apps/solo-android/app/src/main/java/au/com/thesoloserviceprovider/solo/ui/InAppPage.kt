package au.com.thesoloserviceprovider.solo.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView

/** A page from SOLO's own website shown inside the app (privacy notice, terms). */
data class InAppLink(val title: String, val url: String)

/** Returns true for pages on SOLO's own website, which stay inside the app. */
fun isOwnSite(url: String): Boolean = try {
  val uri = Uri.parse(url)
  uri.scheme == "https" && uri.host == Uri.parse(SITE).host
} catch (e: Exception) { false }

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InAppPage(link: InAppLink, onBack: () -> Unit) {
  BackHandler(onBack = onBack)
  Scaffold(
    containerColor = Solo.Night,
    topBar = {
      TopAppBar(
        title = { Text(link.title, style = MaterialTheme.typography.titleLarge) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") } },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Solo.Night, titleContentColor = Solo.Text, navigationIconContentColor = Solo.Text),
      )
    },
  ) { padding ->
    Box(Modifier.fillMaxSize().padding(padding).testTag("in-app-page")) {
      AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
          WebView(context).apply {
            // The privacy notice and terms are plain pages: no JavaScript, files or storage needed.
            settings.javaScriptEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.domStorageEnabled = false
            webViewClient = object : WebViewClient() {
              override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (isOwnSite(url)) return false
                // Anything else (email links, other websites) opens outside the app.
                try { context.startActivity(Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {}
                return true
              }
            }
            loadUrl(link.url)
          }
        },
      )
    }
  }
}
