package au.com.thesoloserviceprovider.solo.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import au.com.thesoloserviceprovider.solo.BillingMessages
import au.com.thesoloserviceprovider.solo.PlanChoice
import au.com.thesoloserviceprovider.solo.ProText
import au.com.thesoloserviceprovider.solo.StoreState
import au.com.thesoloserviceprovider.solo.UiState

/**
 * SOLO AI Pro: what it includes, the plans Google Play offers (prices always from Google
 * Play), and the purchase. Pro bought anywhere else is shown as managed where it was bought,
 * with no link: the app only ever sells through Google Play.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProSheet(
  state: UiState,
  onDismiss: () -> Unit,
  onBuy: (PlanChoice) -> Unit,
  onRestore: () -> Unit,
  onManage: () -> Unit,
  onSignIn: () -> Unit,
  onOpenPage: (InAppLink) -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = Solo.Surface) {
    Column(
      Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding()
        .padding(bottom = 24.dp).testTag("pro-sheet"),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text("SOLO AI Pro", style = MaterialTheme.typography.titleLarge, color = Solo.Gold, modifier = Modifier.semantics { heading() })
      if (state.isPro) {
        Text("You're on SOLO AI Pro", style = MaterialTheme.typography.titleMedium, color = Solo.Text, modifier = Modifier.testTag("pro-active"))
        ProText.renewal(state.pro)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Solo.TextMuted) }
      } else {
        Text("More chats each day, and SOLO working with your apps.", style = MaterialTheme.typography.bodyLarge, color = Solo.Text)
      }

      Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (line in ProText.INCLUDES) {
          Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = Solo.Gold, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(line, style = MaterialTheme.typography.bodyMedium, color = Solo.Text)
          }
        }
      }

      when {
        state.isPro -> ManageSection(state, onManage)
        else -> BuySection(state, onBuy, onRestore, onSignIn, onOpenPage)
      }

      state.billingNote?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = Solo.Gold, modifier = Modifier.testTag("billing-note"))
      }
    }
  }
}

@Composable
private fun ManageSection(state: UiState, onManage: () -> Unit) {
  val pro = state.pro
  when {
    pro?.managedByPlay == true -> OutlinedButton(
      onClick = onManage, shape = RoundedCornerShape(14.dp),
      modifier = Modifier.fillMaxWidth().height(52.dp).testTag("manage-subscription"),
    ) { Text("Manage subscription", color = Solo.Gold, style = MaterialTheme.typography.labelLarge) }
    pro?.pro == true -> Text("Your Pro subscription is managed where you subscribed.",
      style = MaterialTheme.typography.bodyMedium, color = Solo.TextMuted, modifier = Modifier.testTag("managed-elsewhere"))
  }
}

@Composable
private fun BuySection(
  state: UiState,
  onBuy: (PlanChoice) -> Unit,
  onRestore: () -> Unit,
  onSignIn: () -> Unit,
  onOpenPage: (InAppLink) -> Unit,
) {
  when (state.store) {
    StoreState.IDLE, StoreState.LOADING -> Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center) {
      CircularProgressIndicator(color = Solo.Gold, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
    }
    StoreState.UNAVAILABLE -> Text(BillingMessages.UNAVAILABLE + " Please try again later.",
      style = MaterialTheme.typography.bodyMedium, color = Solo.TextMuted, modifier = Modifier.testTag("billing-unavailable"))
    StoreState.READY -> {
      var selected by rememberSaveable { mutableStateOf(state.plans.first().basePlanId) }
      val choice = state.plans.firstOrNull { it.basePlanId == selected } ?: state.plans.first()
      Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (plan in state.plans) PlanRow(plan, plan.basePlanId == choice.basePlanId) { selected = plan.basePlanId }
      }
      if (state.paymentPending) {
        Text(BillingMessages.PENDING, style = MaterialTheme.typography.bodyMedium, color = Solo.Gold, modifier = Modifier.testTag("payment-pending"))
      }
      if (!state.signedIn) {
        Text("Sign in first, so SOLO AI Pro is linked to your account.", style = MaterialTheme.typography.bodyMedium, color = Solo.TextMuted)
        Button(
          onClick = onSignIn, colors = ButtonDefaults.buttonColors(containerColor = Solo.Gold, contentColor = Solo.OnGold),
          shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().height(52.dp).testTag("pro-sign-in"),
        ) { Text("Sign in", style = MaterialTheme.typography.labelLarge) }
      } else {
        Button(
          onClick = { onBuy(choice) }, enabled = !state.billingBusy && !state.paymentPending,
          colors = ButtonDefaults.buttonColors(containerColor = Solo.Gold, contentColor = Solo.OnGold),
          shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().height(52.dp).testTag("pro-buy"),
        ) {
          if (state.billingBusy) CircularProgressIndicator(color = Solo.OnGold, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
          else Text(choice.buttonLabel, style = MaterialTheme.typography.labelLarge)
        }
      }
      Text(
        (if (choice.hasTrial) "Cancel before the free trial ends and you won't be charged. " else "") +
          "The subscription renews automatically at the price shown until you cancel. Cancel anytime in Google Play.",
        style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted, modifier = Modifier.testTag("pro-disclosure"),
      )
      Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { onOpenPage(InAppLink("Terms", "$SITE/terms.html")) }, modifier = Modifier.testTag("pro-terms")) {
          Text("Terms", color = Solo.Gold)
        }
        Text("·", color = Solo.TextMuted)
        TextButton(onClick = { onOpenPage(InAppLink("Privacy notice", "$SITE/privacy.html#solo-ai")) }, modifier = Modifier.testTag("pro-privacy")) {
          Text("Privacy", color = Solo.Gold)
        }
      }
    }
  }
  if (state.signedIn && state.store != StoreState.UNAVAILABLE) {
    TextButton(onClick = onRestore, enabled = !state.billingBusy, modifier = Modifier.testTag("pro-restore")) {
      Text("Restore purchases", color = Solo.Gold)
    }
  }
}

@Composable
private fun PlanRow(plan: PlanChoice, selected: Boolean, onSelect: () -> Unit) {
  val shape = RoundedCornerShape(14.dp)
  Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(shape)
      .border(if (selected) 2.dp else 1.dp, if (selected) Solo.Gold else Solo.Outline, shape)
      .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
      .padding(horizontal = 12.dp, vertical = 10.dp).testTag("plan-${plan.basePlanId}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    RadioButton(selected = selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = Solo.Gold, unselectedColor = Solo.TextMuted))
    Spacer(Modifier.width(12.dp))
    Column {
      Text(plan.title, style = MaterialTheme.typography.titleSmall, color = Solo.Text)
      Text(plan.price, style = MaterialTheme.typography.bodyMedium, color = Solo.Text)
      plan.trial?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Solo.Gold) }
    }
  }
}
