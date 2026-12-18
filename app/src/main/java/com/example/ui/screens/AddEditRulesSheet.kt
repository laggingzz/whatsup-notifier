package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.DiscoveredChatEntity
import com.example.data.local.WatchRuleEntity
import com.example.domain.AlertMode
import com.example.domain.MatchMode
import com.example.domain.RuleTargetType
import com.example.util.SystemStatusHelper

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditRuleSheet(
  existingRule: WatchRuleEntity?,
  discoveredChats: List<DiscoveredChatEntity>,
  lastScanMessage: String?,
  defaultAlertMode: AlertMode,
  onScanWhatsApp: () -> Unit,
  onDismiss: () -> Unit,
  onSaveNew: (
    namesRaw: String,
    selectedDiscovered: Set<DiscoveredChatEntity>,
    targetType: RuleTargetType,
    matchMode: MatchMode,
    alertMode: AlertMode,
    readMessageBody: Boolean,
    repeatUntilDismissed: Boolean,
    keywordFilter: String,
    includeWhatsAppBusiness: Boolean,
  ) -> Unit,
  onSaveEdit: (WatchRuleEntity) -> Unit,
) {
  val context = LocalContext.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  var namesInput by remember(existingRule) { mutableStateOf(existingRule?.displayName.orEmpty()) }
  var targetType by
    remember(existingRule) {
      mutableStateOf(existingRule?.targetType ?: RuleTargetType.CONTACT)
    }
  var matchMode by
    remember(existingRule) { mutableStateOf(existingRule?.matchMode ?: MatchMode.CONTAINS) }
  var alertMode by
    remember(existingRule) { mutableStateOf(existingRule?.alertMode ?: defaultAlertMode) }
  var readMessageBody by
    remember(existingRule) { mutableStateOf(existingRule?.readMessageBody ?: true) }
  var repeatUntilDismissed by
    remember(existingRule) { mutableStateOf(existingRule?.repeatUntilDismissed ?: true) }
  var keywordFilter by
    remember(existingRule) { mutableStateOf(existingRule?.keywordFilter.orEmpty()) }
  var includeBusiness by
    remember(existingRule) { mutableStateOf(existingRule?.includeWhatsAppBusiness ?: true) }

  var selectedDiscovered by remember { mutableStateOf<Set<DiscoveredChatEntity>>(emptySet()) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(
        text =
          if (existingRule == null) "Add WhatsApp Contacts or Groups"
          else "Edit Priority Rule",
        style = MaterialTheme.typography.headlineSmall,
      )

      // Direct from WhatsApp section (no phone Contacts app used)
      if (existingRule == null) {
        Card(
          colors =
            CardDefaults.cardColors(
              containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            ),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          shape = RoundedCornerShape(16.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "DIRECT FROM WHATSAPP (AUTO-CAPTURED)",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text =
                "Contacts and groups from WhatsApp chats you open or receive notifications from appear here automatically—never pulled from your phone Contacts.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = onScanWhatsApp,
                modifier = Modifier.weight(1f).height(48.dp).testTag("btn_scan_whatsapp"),
                shape = RoundedCornerShape(12.dp),
              ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Scan WhatsApp")
              }
              OutlinedButton(
                onClick = { SystemStatusHelper.openWhatsApp(context) },
                modifier = Modifier.weight(1f).height(48.dp).testTag("btn_open_whatsapp"),
                shape = RoundedCornerShape(12.dp),
              ) {
                Icon(
                  Icons.AutoMirrored.Filled.OpenInNew,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Open WhatsApp")
              }
            }

            if (!lastScanMessage.isNullOrBlank()) {
              Text(
                text = lastScanMessage,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            if (discoveredChats.isNotEmpty()) {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                discoveredChats.forEach { chat ->
                  val isSelected = chat in selectedDiscovered
                  FilterChip(
                    selected = isSelected,
                    onClick = {
                      selectedDiscovered =
                        if (isSelected) selectedDiscovered - chat else selectedDiscovered + chat
                    },
                    label = {
                      val biz = if (chat.isBusiness) " • Biz" else ""
                      Text("${chat.displayName} (${chat.targetType.label}$biz)")
                    },
                    leadingIcon = {
                      if (isSelected) {
                        Icon(
                          Icons.Default.Check,
                          contentDescription = null,
                          modifier = Modifier.size(16.dp),
                        )
                      } else {
                        Icon(
                          if (chat.targetType == RuleTargetType.GROUP) Icons.Default.Groups
                          else Icons.Default.Person,
                          contentDescription = null,
                          modifier = Modifier.size(16.dp),
                        )
                      }
                    },
                  )
                }
              }
            }
          }
        }
      }

      // Target Type Selector: Contact vs Group
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "OR ENTER WHATSAPP NAME(S) MANUALLY",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          RuleTargetType.entries.forEachIndexed { index, type ->
            SegmentedButton(
              selected = targetType == type,
              onClick = { targetType = type },
              shape = SegmentedButtonDefaults.itemShape(index, RuleTargetType.entries.size),
              icon = {
                Icon(
                  imageVector =
                    if (type == RuleTargetType.CONTACT) Icons.Default.Person
                    else Icons.Default.Groups,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
              },
              modifier = Modifier.testTag("seg_type_${type.name.lowercase()}"),
            ) {
              Text(type.label)
            }
          }
        }
      }

      // Name input (supports multiple comma-separated names when creating)
      OutlinedTextField(
        value = namesInput,
        onValueChange = { namesInput = it },
        label = {
          Text(
            if (existingRule == null) {
              if (targetType == RuleTargetType.CONTACT)
                "WhatsApp contact name(s) — separate with commas"
              else "WhatsApp group name(s) — separate with commas"
            } else {
              "Exact name on WhatsApp"
            }
          )
        },
        placeholder = {
          Text(
            if (targetType == RuleTargetType.CONTACT) "e.g. Mom, Sarah, Dr. Patel"
            else "e.g. Family Emergency, Ops Team"
          )
        },
        modifier = Modifier.fillMaxWidth().testTag("input_rule_names"),
        minLines = if (existingRule == null) 2 else 1,
        maxLines = 4,
      )

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      // What to give: Alarm Mode
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "WHAT TO GIVE WHEN MESSAGE ARRIVES",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          AlertMode.entries.forEachIndexed { index, mode ->
            SegmentedButton(
              selected = alertMode == mode,
              onClick = { alertMode = mode },
              shape = SegmentedButtonDefaults.itemShape(index, AlertMode.entries.size),
              modifier = Modifier.testTag("seg_alert_${mode.name.lowercase()}"),
            ) {
              Text(mode.shortLabel, maxLines = 1)
            }
          }
        }
      }

      // TTS & Repeat Options
      if (alertMode != AlertMode.ALARM_ONLY) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Read Message Text Aloud", style = MaterialTheme.typography.titleMedium)
            Text(
              text =
                if (readMessageBody) "Speaks sender name and full message content"
                else "Privacy mode: speaks sender/group name only",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = readMessageBody,
            onCheckedChange = { readMessageBody = it },
            modifier = Modifier.testTag("switch_read_message_body"),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text("Repeat Until Turned Off", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "Keeps alarming / speaking aloud until you dismiss it",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = repeatUntilDismissed,
          onCheckedChange = { repeatUntilDismissed = it },
          modifier = Modifier.testTag("switch_repeat_until_off"),
        )
      }

      // Match Mode & Keyword filter
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "MATCHING & FILTERS",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          MatchMode.entries.forEachIndexed { index, mode ->
            SegmentedButton(
              selected = matchMode == mode,
              onClick = { matchMode = mode },
              shape = SegmentedButtonDefaults.itemShape(index, MatchMode.entries.size),
            ) {
              Text(mode.label)
            }
          }
        }
      }

      OutlinedTextField(
        value = keywordFilter,
        onValueChange = { keywordFilter = it },
        label = { Text("Optional keyword filter (blank = every message)") },
        placeholder = { Text("e.g. urgent, call me, otp") },
        modifier = Modifier.fillMaxWidth().testTag("input_keyword_filter"),
        singleLine = true,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text("Include WhatsApp Business", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "Also match notifications from WhatsApp Business",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(checked = includeBusiness, onCheckedChange = { includeBusiness = it })
      }

      val canSave = namesInput.isNotBlank() || selectedDiscovered.isNotEmpty()
      Button(
        onClick = {
          if (existingRule == null) {
            onSaveNew(
              namesInput,
              selectedDiscovered,
              targetType,
              matchMode,
              alertMode,
              readMessageBody,
              repeatUntilDismissed,
              keywordFilter,
              includeBusiness,
            )
          } else {
            val cleaned = namesInput.trim().ifBlank { existingRule.displayName }
            onSaveEdit(
              existingRule.copy(
                displayName = cleaned,
                targetType = targetType,
                matchMode = matchMode,
                alertMode = alertMode,
                readMessageBody = readMessageBody,
                repeatUntilDismissed = repeatUntilDismissed,
                keywordFilter = keywordFilter.trim(),
                includeWhatsAppBusiness = includeBusiness,
              )
            )
          }
        },
        enabled = canSave,
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("btn_save_rule"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Text(
          if (existingRule == null) {
            val count =
              namesInput.split(',', '\n', ';').count { it.trim().isNotEmpty() } +
                selectedDiscovered.size
            if (count > 1) "Save $count Priority Rules" else "Save Priority Rule"
          } else {
            "Update Rule"
          }
        )
      }
    }
  }
}
