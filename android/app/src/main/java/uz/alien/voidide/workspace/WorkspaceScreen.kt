package uz.alien.voidide.workspace

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import uz.alien.voidide.R
import uz.alien.voidide.editor.theme.EditorTheme
import uz.alien.voidide.editor.view.CodeView
import uz.alien.voidide.ui.components.VoidScaffold
import uz.alien.voidide.ui.theme.VoidTheme

/**
 * The workspace of one project, full screen (no bottom bar). For now the bare code editor on a
 * scratch file, kept only while the screen lives: project files, language help (pairs, smart
 * Enter, suggestions), the console and Run come with the next modules.
 */
@Composable
fun WorkspaceScreen(projectId: String, onBack: () -> Unit) {
    // The editor's own palette, its day or night variant with the app
    val dark = VoidTheme.colors.isDark
    val theme = remember(dark) { EditorTheme.resolve(EditorTheme.DEFAULT, systemDark = dark) }
    var code by rememberSaveable { mutableStateOf(SCRATCH) }

    VoidScaffold(
        title = projectId,
        onBack = onBack,
        actions = {
            IconButton(onClick = {}, enabled = false) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_run))
            }
        },
    ) { padding ->
        AndroidView(
            factory = { context ->
                CodeView(context).apply {
                    setText(code)
                    listener = CodeView.Listener { view, textChanged -> if (textChanged) code = view.text }
                }
            },
            update = { view -> if (view.theme != theme) view.theme = theme },
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize(),
        )
    }
}

private val SCRATCH = """
    |# Scratch file: running comes later.
    |
    |def greet(name: str = "world") -> str:
    |    ""${'"'}Say hello.""${'"'}
    |    return f"Hello, {name}!"
    |
    |
    |for word in ["Python", "phone", "Void"]:
    |    print(greet(word))
    |""".trimMargin()
