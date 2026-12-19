package kr.engdict.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kr.engdict.app.AppViewModel
import kr.engdict.app.QuizQuestion

@Composable
fun QuizScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    var question by remember { mutableStateOf<QuizQuestion?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }

    LaunchedEffect(round) {
        question = vm.nextQuestion(previous = question?.lemma)
        selected = null
        loaded = true
    }

    val q = question
    if (loaded && q == null) {
        Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                "단어장에 단어를 추가하면 퀴즈를 풀 수 있어요.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    if (q == null) return

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("이번 퀴즈 $score / $total", style = MaterialTheme.typography.labelLarge)
        Text("다음 단어의 뜻은?", style = MaterialTheme.typography.bodyLarge)
        Text(q.lemma, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)

        q.options.forEachIndexed { i, option ->
            val answered = selected != null
            val color = when {
                !answered -> null
                i == q.answerIndex -> Color(0xFF2E7D32)
                i == selected -> MaterialTheme.colorScheme.error
                else -> null
            }
            if (color != null) {
                Button(
                    onClick = {},
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
                ) { Text(option, Modifier.fillMaxWidth()) }
            } else {
                OutlinedButton(
                    onClick = {
                        if (!answered) {
                            selected = i
                            val ok = i == q.answerIndex
                            total++
                            if (ok) score++
                            vm.recordAnswer(q.lemma, ok)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(option, Modifier.fillMaxWidth()) }
            }
        }

        if (selected != null) {
            Text(
                if (selected == q.answerIndex) "정답이에요!" else "아쉬워요. 초록색이 정답이에요.",
                style = MaterialTheme.typography.titleMedium,
            )
            Button(onClick = { round++ }, modifier = Modifier.align(Alignment.End)) { Text("다음 문제") }
        }
    }
}
