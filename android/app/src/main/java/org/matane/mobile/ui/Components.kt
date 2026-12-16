package org.matane.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.matane.mobile.AppActions
import org.matane.mobile.Book

@Composable
internal fun Heading(
    title: String,
    subtitle: String? = null,
    back: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp)
            .padding(start = if (back == null) 20.dp else 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (back != null) IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
        Column(Modifier.weight(1f)) {
            Text(
                title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold,
                style = if (back == null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
            )
            if (!subtitle.isNullOrBlank()) Caption(subtitle)
        }
        trailing()
    }
}

@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier, lines: Int = 1) {
    Text(
        text, modifier, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = lines, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun QueryField(
    query: String,
    hint: String,
    onChange: (String) -> Unit,
    modifier: Modifier=Modifier,
    onSearch: ((String) -> Unit)? = null,
) {
    val focus = LocalFocusManager.current
    fun submit() {
        focus.clearFocus()
        onSearch?.invoke(query.trim())
    }
    TextField(
        query, onChange, singleLine = true,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            Row {
                if (query.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Rounded.Close, "清空") }
                if (onSearch != null) IconButton(onClick = ::submit) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, "搜索", tint = MaterialTheme.colorScheme.primary)
                }
            }
        },
        shape = RoundedCornerShape(24.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
        ),
    )
}

@Composable
internal fun Notice(
    icon: ImageVector,
    title: String,
    hint: String = "",
    label: String? = null,
    action: () -> Unit = {},
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
            Icon(icon, null, Modifier.padding(16.dp).size(32.dp))
        }
        Text(title, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        if (hint.isNotBlank()) Text(
            hint, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (label != null) FilledTonalButton(action) { Text(label) }
    }
}

@Composable
internal fun Tag(text: String, modifier: Modifier = Modifier, warning: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier, shape = RoundedCornerShape(6.dp),
        color = if (warning) colors.errorContainer else colors.primaryContainer,
        contentColor = if (warning) colors.onErrorContainer else colors.onPrimaryContainer,
    ) {
        Text(
            text, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
internal fun Cover(book: Book, actions: AppActions, modifier: Modifier, paid:Boolean=book.hasPaidChapters()) {
    val file by produceState<File?>(null, book.sourceId, book.url, book.cover) {
        value = null
        if (book.cover.isNotBlank()) value = try {
            withContext(Dispatchers.IO) { actions.cover(book) }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
    }
    val colors = MaterialTheme.colorScheme
    val gradient = listOf(colors.primaryContainer, colors.tertiaryContainer)
    Box(
        modifier.aspectRatio(0.71f).clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(gradient)), contentAlignment = Alignment.Center,
    ) {
        Text(
            "✦", color = colors.onPrimaryContainer.copy(alpha = .60f),
            fontWeight = FontWeight.Black, fontSize = 24.sp,
        )
        if (file != null) AsyncImage(file, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (paid) {
            Text("含付费", Modifier.align(Alignment.BottomStart).padding(2.dp)
                .background(Color(0xF53D260C),RoundedCornerShape(5.dp)).padding(horizontal=3.dp,vertical=2.dp),
                color=Color(0xFFFFD88D),fontSize=10.sp,lineHeight=12.sp,maxLines=1,fontWeight=FontWeight.Bold)
        }
    }
}

@Composable
internal fun Entry(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    compact: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = { Icon(Icons.Rounded.ChevronRight, null) },
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = if (compact) 4.dp else 10.dp).heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) Caption(subtitle, lines = 2)
        }
        trailing()
    }
}

@Composable
internal fun Confirm(title: String, detail: String, label: String, close: () -> Unit, accept: () -> Unit) {
    AlertDialog(
        onDismissRequest = close, title = { Text(title) }, text = { Text(detail) },
        confirmButton = { TextButton({ close(); accept() }) { Text(label) } },
        dismissButton = { TextButton(close) { Text("取消") } },
    )
}
