package com.rushi.wrriter.ui.notelist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rushi.wrriter.R
import com.rushi.wrriter.ui.theme.WrriterTheme

/** The small capitals above a group, like FOLDERS and NOTES on the desktop. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = WrriterTheme.textStyles.label.copy(fontWeight = FontWeight.SemiBold),
        color = WrriterTheme.colors.tx3,
        modifier = modifier.padding(
            start = WrriterTheme.spacing.s4,
            end = WrriterTheme.spacing.s4,
            top = WrriterTheme.spacing.s4,
            bottom = WrriterTheme.spacing.s1,
        ),
    )
}

/** A folder in a list. Taller than the desktop's 32px so a finger can hit it. */
@Composable
fun FolderRow(name: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(WrriterTheme.radii.small)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = WrriterTheme.spacing.s4),
        horizontalArrangement = Arrangement.spacedBy(WrriterTheme.spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_folder_tinted),
            contentDescription = "Folder",
            tint = WrriterTheme.colors.fold,
            modifier = Modifier.size(20.dp),
        )
        Text(
            name,
            style = WrriterTheme.textStyles.ui,
            color = WrriterTheme.colors.tx,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
