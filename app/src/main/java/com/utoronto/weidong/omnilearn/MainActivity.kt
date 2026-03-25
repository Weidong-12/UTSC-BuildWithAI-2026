package com.utoronto.weidong.omnilearn

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.airbnb.lottie.compose.*
import com.utoronto.weidong.omnilearn.ui.theme.OmniLearnTheme
import com.utoronto.weidong.omnilearn.network.GeminiClient
import com.utoronto.weidong.omnilearn.network.AIEngine
import com.utoronto.weidong.omnilearn.models.User
import com.utoronto.weidong.omnilearn.models.ReviewProject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

// 数据模型
data class ChatMessage(val id: String = UUID.randomUUID().toString(), val text: String, val isUser: Boolean, val feedback: Int = 0)

val UofTNavy = Color(0xFF002A5C)
val BackgroundGray = Color(0xFFF4F5F7)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OmniLearnTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = BackgroundGray) {
                    ReviewDashboardScreen()
                }
            }
        }
    }
}

@Composable
fun ReviewDashboardScreen() {
    val context = LocalContext.current

    // 🌟 TTS 语音引擎初始化
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context) {
        val textToSpeech = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
            }
        }
        tts = textToSpeech
        onDispose {
            textToSpeech.stop()
            textToSpeech.shutdown()
        }
    }

    // 🌟 清洗并朗读文本的辅助函数
    val onPlayAudio: (String) -> Unit = { textToRead ->
        val cleanText = textToRead.replace(Regex("[*\$#]"), "").replace("\\", "")
        tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, null)
    }

    var currentUser by remember { mutableStateOf(User(globalTags = listOf("International Student", "ADHD-Friendly"))) }

    // 🌟 纯净的“新用户初始空间”
    val courseProjects = remember {
        mutableStateListOf(
            ReviewProject(
                subjectId = "Welcome Space",
                subjectType = "General",
                rawContent = "I am ready to help you learn. Please upload your syllabus, notes, or add a specific course.",
                remainingTime = 0
            )
        )
    }
    var currentProject by remember { mutableStateOf(courseProjects[0]) }

    // 🌟 新用户开场白
    var messages by remember {
        mutableStateOf(listOf(
            ChatMessage(
                text = "Hi Weidong! Welcome to OmniLearn. I am your AI Adaptive Learning Specialist. Click the top bar to add your first course, or upload a document to get started!",
                isUser = false
            )
        ))
    }

    var userOverrideInput by remember { mutableStateOf("") }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showCourseDialog by remember { mutableStateOf(false) }
    var newCourseName by remember { mutableStateOf("") }
    var newCourseTime by remember { mutableStateOf("45") }
    var isAIThinking by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }

    // Lottie 动画状态控制
    var showRewardAnimation by remember { mutableStateOf(false) }
    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.celebration_navy))
    val progress by animateLottieCompositionAsState(composition, isPlaying = showRewardAnimation, restartOnPlay = true)

    LaunchedEffect(progress) {
        if (progress == 1f) showRewardAnimation = false // 播放完毕自动隐藏
    }

    LaunchedEffect(currentProject.subjectId) {
        while (currentProject.remainingTime > 0) {
            delay(60000)
            currentProject = currentProject.copy(remainingTime = currentProject.remainingTime - 1)
            val index = courseProjects.indexOfFirst { it.subjectId == currentProject.subjectId }
            if (index != -1) courseProjects[index] = currentProject
        }
    }

    LaunchedEffect(messages.size, isAIThinking) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size)
    }

    val onFeedbackChange = { messageId: String, newFeedback: Int ->
        messages = messages.map { msg -> if (msg.id == messageId) msg.copy(feedback = newFeedback) else msg }
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val actionText = if (newFeedback == 1) "Helpful" else "Needs Improvement"
            snackbarHostState.showSnackbar("Feedback recorded ($actionText). We will adjust future prompts!")
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = { TopStudyBar(subject = currentProject.subjectId, time = currentProject.remainingTime, onTitleClick = { showCourseDialog = true }, onProfileClick = { showSettingsDialog = true }) },
        bottomBar = {
            StyleOverrideBar(
                value = userOverrideInput,
                onValueChange = { userOverrideInput = it },
                isThinking = isAIThinking,
                onSend = { queryText, mediaBytes, mimeType ->
                    if ((queryText.isNotBlank() || mediaBytes != null) && !isAIThinking) {
                        val finalQuery = if (queryText.isBlank()) "Please analyze the attached file." else queryText

                        val historyString = messages.takeLast(4).joinToString("\n") {
                            if (it.isUser) "User: ${it.text}" else "OmniLearn: ${it.text}"
                        }

                        messages = messages + ChatMessage(text = finalQuery, isUser = true)
                        userOverrideInput = ""
                        isAIThinking = true

                        scope.launch {
                            val prompt = AIEngine.generateMasterPrompt(currentUser, currentProject, finalQuery, historyString)

                            val result = GeminiClient.getAdaptedContent(prompt, mediaBytes, mimeType)

                            val rawText = result ?: "System: Connection lost."
                            var finalText = rawText
                            var shouldAutoPlay = false

                            if (finalText.contains("[READ]", ignoreCase = true)) {
                                finalText = finalText.replace("[READ]", "", ignoreCase = true).trim()
                                shouldAutoPlay = true
                            }

                            if (finalText.contains("[CORRECT]", ignoreCase = true)) {
                                finalText = finalText.replace("[CORRECT]", "", ignoreCase = true).trim()
                                showRewardAnimation = true
                            } else if (finalText.contains("[WRONG]", ignoreCase = true)) {
                                finalText = finalText.replace("[WRONG]", "❌ ", ignoreCase = true).trim()
                            }

                            messages = messages + ChatMessage(text = finalText, isUser = false)
                            isAIThinking = false

                            if (shouldAutoPlay) {
                                onPlayAudio(finalText)
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().background(BackgroundGray),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(messages) { msg ->
                    ChatBubble(
                        message = msg,
                        onFeedback = { onFeedbackChange(msg.id, it) },
                        onPlayAudio = { onPlayAudio(msg.text) }
                    )
                }

                item {
                    AnimatedVisibility(visible = isAIThinking, enter = fadeIn(), exit = fadeOut()) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
                            Surface(color = Color.White, shape = RoundedCornerShape(18.dp), shadowElevation = 1.dp) {
                                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = UofTNavy, strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text("OmniLearn is adapting...", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = showRewardAnimation && progress < 1f,
                enter = fadeIn(animationSpec = tween(300)),
                exit = fadeOut(animationSpec = tween(800)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                LottieAnimation(
                    composition = composition,
                    progress = { progress },
                    modifier = Modifier.size(400.dp)
                )
            }
        }
    }

    if (showCourseDialog) {
        AlertDialog(
            onDismissRequest = { showCourseDialog = false },
            title = { Text("My Courses", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    courseProjects.forEach { project ->
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                currentProject = project
                                messages = messages + ChatMessage(text = "System context switched to ${project.subjectId}.", isUser = false)
                                showCourseDialog = false
                            }
                        ) { Text("${project.subjectId} (${project.remainingTime} mins)", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start, color = UofTNavy) }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                    Text("Add Custom Course", style = MaterialTheme.typography.labelMedium, color = Color.Gray)
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(value = newCourseName, onValueChange = { newCourseName = it }, label = { Text("Course Code") }, modifier = Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(value = newCourseTime, onValueChange = { newCourseTime = it }, label = { Text("Time (mins)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    Button(
                        modifier = Modifier.padding(top = 12.dp).fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = UofTNavy),
                        onClick = {
                            if (newCourseName.isNotBlank()) {
                                courseProjects.add(ReviewProject(subjectId = newCourseName, subjectType = "Custom", rawContent = "New context...", remainingTime = newCourseTime.toIntOrNull() ?: 45))
                                newCourseName = ""
                                newCourseTime = "45"
                            }
                        }
                    ) { Text("Add & Save") }
                }
            },
            confirmButton = { TextButton(onClick = { showCourseDialog = false }) { Text("Close", color = UofTNavy) } }
        )
    }

    if (showSettingsDialog) { UserSettingsDialog(user = currentUser, onDismiss = { showSettingsDialog = false }, onSave = { currentUser = currentUser.copy(globalTags = it) }) }
}

@Composable
fun ChatBubble(message: ChatMessage, onFeedback: (Int) -> Unit, onPlayAudio: () -> Unit = {}) {
    val isUser = message.isUser
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = if (isUser) Alignment.End else Alignment.Start) {
        Surface(
            color = if (isUser) UofTNavy else Color.White,
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = if (isUser) 18.dp else 4.dp, bottomEnd = if (isUser) 4.dp else 18.dp),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(if (isUser) 0.85f else 0.95f)
        ) {
            Column {
                if (isUser) {
                    Text(text = message.text, modifier = Modifier.padding(14.dp), color = Color.White, style = MaterialTheme.typography.bodyLarge)
                } else {
                    DynamicHeightLaTeXRenderer(message.text)
                }

                if (!isUser) {
                    HorizontalDivider(color = BackgroundGray, thickness = 1.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onPlayAudio, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Read Aloud", tint = UofTNavy, modifier = Modifier.size(24.dp))
                        }

                        Row {
                            IconButton(onClick = { onFeedback(if (message.feedback == 1) 0 else 1) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Check, contentDescription = "Helpful", tint = if (message.feedback == 1) UofTNavy else Color.LightGray, modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = { onFeedback(if (message.feedback == -1) 0 else -1) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Not Helpful", tint = if (message.feedback == -1) Color.Red.copy(alpha = 0.7f) else Color.LightGray, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun parseSimpleMarkdown(text: String): androidx.compose.ui.text.AnnotatedString {
    return androidx.compose.ui.text.buildAnnotatedString {
        var lastIndex = 0
        val regex = Regex("\\*\\*([\\s\\S]*?)\\*\\*")

        regex.findAll(text).forEach { match ->
            append(text.substring(lastIndex, match.range.first))
            pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = UofTNavy))
            append(match.groupValues[1])
            pop()
            lastIndex = match.range.last + 1
        }
        if (lastIndex < text.length) {
            append(text.substring(lastIndex))
        }
    }
}

@Composable
fun DynamicHeightLaTeXRenderer(content: String) {
    var webViewHeight by remember { mutableStateOf(40) }
    var loadedContent by remember { mutableStateOf("") }

    var cleanContent = content.replace("\\$", "$")
    cleanContent = cleanContent.replace(Regex("\\*\\*([\\s\\S]*?)\\*\\*")) { matchResult -> "<b>${matchResult.groupValues[1]}</b>" }

    val html = """
        <!DOCTYPE html>
        <html>
        <head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
            <style>
                body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; font-size: 16px; margin: 0; padding: 12px; line-height: 1.6; color: #1C1E21; overflow-y: hidden; white-space: pre-wrap; word-wrap: break-word; }
                b { color: #002A5C; font-weight: bold; background-color: #E6F0FA; padding: 2px 4px; border-radius: 4px; } 
            </style>
            <script>
                MathJax = {
                    tex: { inlineMath: [['$', '$'], ['\\(', '\\)']], displayMath: [['$$', '$$'], ['\\[', '\\]']], processEscapes: true },
                    startup: {
                        pageReady: () => { 
                            return MathJax.startup.defaultPageReady().then(() => { 
                                var h = Math.max(document.body.scrollHeight, document.documentElement.scrollHeight); 
                                HeightProvider.updateHeight(h); 
                            }); 
                        }
                    }
                };
            </script>
            <script id="MathJax-script" async src="https://cdn.jsdelivr.net/npm/mathjax@3/es5/tex-chtml.js"></script>
        </head>
        <body><div id="math-content">$cleanContent</div></body>
        </html>
    """.trimIndent()

    Box(modifier = Modifier.height(webViewHeight.dp).fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    setBackgroundColor(0)
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false

                    addJavascriptInterface(object {
                        @JavascriptInterface
                        fun updateHeight(height: Float) {
                            Handler(Looper.getMainLooper()).post {
                                val newHeight = height.toInt() + 25
                                if (kotlin.math.abs(webViewHeight - newHeight) > 2) {
                                    webViewHeight = newHeight
                                }
                            }
                        }
                    }, "HeightProvider")
                }
            },
            update = { view ->
                if (loadedContent != cleanContent) {
                    view.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                    loadedContent = cleanContent
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopStudyBar(subject: String, time: Int, onTitleClick: () -> Unit, onProfileClick: () -> Unit) {
    TopAppBar(
        title = {
            Column(modifier = Modifier.clickable { onTitleClick() }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(subject, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = UofTNavy)
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = UofTNavy)
                }
                Text("Focus: $time mins remaining", style = MaterialTheme.typography.labelMedium, color = Color.Gray)
            }
        },
        actions = { IconButton(onClick = onProfileClick) { Icon(Icons.Default.AccountCircle, "Profile", Modifier.size(36.dp), tint = UofTNavy) } },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
    )
}

@Composable
fun StyleOverrideBar(value: String, onValueChange: (String) -> Unit, isThinking: Boolean, onSend: (String, ByteArray?, String?) -> Unit) {
    val context = LocalContext.current
    var showAttachMenu by remember { mutableStateOf(false) }
    var attachedFileUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var attachedMimeType by remember { mutableStateOf<String?>(null) }
    var attachedFileName by remember { mutableStateOf("") }

    val filePickerLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            attachedFileUri = uri
            attachedMimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
            attachedFileName = "File Attached"
        }
    }

    Surface(shadowElevation = 16.dp, color = Color.White) {
        Column {
            if (attachedFileUri != null) {
                Row(modifier = Modifier.padding(start = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = UofTNavy, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("$attachedFileName. Ready for AI.", style = MaterialTheme.typography.labelMedium, color = UofTNavy)
                    IconButton(onClick = { attachedFileUri = null; attachedMimeType = null }) { Icon(Icons.Default.Close, "Remove", modifier = Modifier.size(16.dp)) }
                }
            }
            Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).navigationBarsPadding().imePadding().fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(onClick = { showAttachMenu = true }, enabled = !isThinking) { Icon(Icons.Default.Add, "Attach", tint = Color.Gray, modifier = Modifier.size(28.dp)) }
                    DropdownMenu(expanded = showAttachMenu, onDismissRequest = { showAttachMenu = false }) {
                        DropdownMenuItem(text = { Text("Upload Image") }, onClick = { showAttachMenu = false; filePickerLauncher.launch("image/*") })
                        DropdownMenuItem(text = { Text("Upload PDF") }, onClick = { showAttachMenu = false; filePickerLauncher.launch("application/pdf") })
                        // 🌟 核心：补齐了音频上传
                        DropdownMenuItem(text = { Text("Upload Audio") }, onClick = { showAttachMenu = false; filePickerLauncher.launch("audio/*") })
                    }
                }
                OutlinedTextField(
                    value = value, onValueChange = onValueChange, modifier = Modifier.weight(1f),
                    placeholder = { Text(if (isThinking) "AI is adapting..." else "Ask OmniLearn...") },
                    enabled = !isThinking, shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = UofTNavy, cursorColor = UofTNavy), maxLines = 3
                )
                Spacer(modifier = Modifier.width(12.dp))
                FloatingActionButton(
                    onClick = {
                        var fileBytes: ByteArray? = null
                        attachedFileUri?.let { uri -> try { context.contentResolver.openInputStream(uri)?.use { fileBytes = it.readBytes() } } catch (e: Exception) { e.printStackTrace() } }
                        onSend(value, fileBytes, attachedMimeType)
                        attachedFileUri = null
                        attachedMimeType = null
                    },
                    shape = CircleShape, containerColor = if ((value.isNotBlank() || attachedFileUri != null) && !isThinking) UofTNavy else Color.LightGray, elevation = FloatingActionButtonDefaults.elevation(0.dp)
                ) { Icon(Icons.Default.Send, "Send", tint = Color.White) }
            }
        }
    }
}

@Composable
fun UserSettingsDialog(user: User, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    val availableTags = remember { mutableStateListOf("International Student", "ADHD-Friendly", "Visual Learner", "ELI5").apply { user.globalTags.forEach { if (!contains(it)) add(it) } } }
    val selectedTags = remember { mutableStateListOf<String>().apply { addAll(user.globalTags) } }
    var newCustomTag by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Learning Profile", fontWeight = FontWeight.Bold, color = UofTNavy) },
        text = {
            Column {
                Text("Select to personalize AI responses:", style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
                Spacer(modifier = Modifier.height(12.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
                    items(availableTags) { tag ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { if (selectedTags.contains(tag)) selectedTags.remove(tag) else selectedTags.add(tag) }) {
                            Checkbox(checked = selectedTags.contains(tag), onCheckedChange = { if (it) selectedTags.add(tag) else selectedTags.remove(tag) }, colors = CheckboxDefaults.colors(checkedColor = UofTNavy))
                            Text(tag, style = MaterialTheme.typography.bodyMedium, color = Color.DarkGray)
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                Text("Add custom tag:", style = MaterialTheme.typography.labelMedium, color = UofTNavy)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = newCustomTag, onValueChange = { newCustomTag = it }, placeholder = { Text("e.g. Speak in Chinese") }, modifier = Modifier.weight(1f), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = UofTNavy))
                    IconButton(onClick = { if (newCustomTag.isNotBlank() && !availableTags.contains(newCustomTag)) { availableTags.add(newCustomTag); selectedTags.add(newCustomTag); newCustomTag = "" } }) { Icon(Icons.Default.Add, "Add Tag", tint = UofTNavy) }
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(selectedTags.toList()); onDismiss() }, colors = ButtonDefaults.buttonColors(containerColor = UofTNavy)) { Text("Save Settings") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Color.Gray) } }
    )
}