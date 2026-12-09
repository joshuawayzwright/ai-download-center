package au.com.thesoloserviceprovider.solo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import au.com.thesoloserviceprovider.solo.Onboarding
import kotlinx.coroutines.launch

/** The first-run introduction: three pages and Skip. [onDone] runs on Skip or Get started. */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
  val pages = Onboarding.PAGES
  val pager = rememberPagerState { pages.size }
  val scope = rememberCoroutineScope()
  val last = pager.currentPage == pages.lastIndex
  BackHandler(enabled = pager.currentPage > 0) { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }
  Column(Modifier.fillMaxSize().background(Solo.Night).windowInsetsPadding(SoloInsets.bars).testTag("onboarding")) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
      TextButton(onClick = onDone, modifier = Modifier.testTag("onboarding-skip")) { Text("Skip", color = Solo.TextMuted) }
    }
    HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { index ->
      val page = pages[index]
      Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        when (index) {
          0 -> SoloAvatar(120.dp)
          else -> Box(Modifier.size(96.dp).clip(CircleShape).background(Solo.Surface).border(1.dp, Solo.Outline, CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(if (index == 1) Icons.Outlined.Lock else Icons.Outlined.Handyman, contentDescription = null,
              tint = Solo.Gold, modifier = Modifier.size(44.dp))
          }
        }
        Spacer(Modifier.height(28.dp))
        Text(page.title, style = MaterialTheme.typography.headlineMedium, color = Solo.Text, textAlign = TextAlign.Center,
          modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(14.dp))
        Text(page.body, style = MaterialTheme.typography.bodyLarge, color = Solo.TextMuted, textAlign = TextAlign.Center)
        if (page.examples.isNotEmpty()) {
          Spacer(Modifier.height(18.dp))
          for (example in page.examples) {
            Text("“$example”", style = MaterialTheme.typography.bodyMedium, color = Solo.Text,
              modifier = Modifier.padding(vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Solo.Surface)
                .border(1.dp, Solo.Outline, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp))
          }
        }
      }
    }
    Row(
      Modifier.fillMaxWidth().padding(20.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(Modifier.semantics { contentDescription = "Page ${pager.currentPage + 1} of ${pages.size}" },
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (i in pages.indices) {
          Box(Modifier.size(if (i == pager.currentPage) 10.dp else 8.dp).clip(CircleShape)
            .background(if (i == pager.currentPage) Solo.Gold else Solo.Outline))
        }
      }
      Button(
        onClick = { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
        colors = ButtonDefaults.buttonColors(containerColor = Solo.Gold, contentColor = Solo.OnGold),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.testTag("onboarding-next"),
      ) { Text(if (last) "Get started" else "Next", style = MaterialTheme.typography.labelLarge) }
    }
  }
}
