package com.example.paymentapp

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.paymentapp.ui.theme.PaymentappTheme
import android.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class MainActivity : ComponentActivity() {
    private val PRE_SHARED_KEY_B64 = "B+ZQyq92glZuC5KzFUIttic7/ndrDlreiXCeRRhTGUs="
    private var decryptionKey: SecretKey? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        initPreSharedKey()

        val amount = intent.getStringExtra("AMOUNT") ?: "0"
        val orderId = intent.getStringExtra("ORDER_ID") ?: "없음"
        val productName = intent.getStringExtra("PRODUCT_NAME") ?: "없음"
        val cardEncB64 = intent.getStringExtra("CARD_ENC")
        val maskedCard = cardEncB64?.let { tryDecryptAndMask(it) } ?: "미제공"
        setContent {
            PaymentappTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    PaymentScreen(
                        amount = amount,
                        orderId = orderId,
                        productName = productName,
                        maskedCard = maskedCard,
                        onApprove = { approvePayment(orderId) },
                        onCancel = { cancelPayment() },
                        onFail = { failPayment() },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    private fun initPreSharedKey() {
        try {
            val raw = Base64.decode(PRE_SHARED_KEY_B64, Base64.NO_WRAP)
            if (raw.size == 32) {
                decryptionKey = SecretKeySpec(raw, "AES")
                android.util.Log.d("PaymentApp", "복호화 키 초기화 성공")
            } else {
                decryptionKey = null
            }
            raw.fill(0)
        } catch (e: Exception) {
            android.util.Log.e("PaymentApp", "복호화 키 초기화 실패: ${e.message}")
            decryptionKey = null
        }
    }
    /** CARD_ENC(Base64: IV+Ciphertext) 복호화 → 마스킹 문자열 반환 */
    private fun tryDecryptAndMask(cardEncB64: String): String {
        val key = decryptionKey ?: return "복호화불가"
        return try {
            val combined = Base64.decode(cardEncB64, Base64.NO_WRAP)
            if (combined.size <= 12) return "복호화불가"

            val iv = combined.copyOfRange(0, 12)
            val enc = combined.copyOfRange(12, combined.size)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val plainBytes = cipher.doFinal(enc)

            // 바이트 → 문자열
            val plain = String(plainBytes, Charsets.UTF_8)

            // 즉시 zero-fill
            plainBytes.fill(0)

            // 마스킹: 마지막 4자리만 노출
            maskCard(plain)
        } catch (e: Exception) {
            "복호화실패"
        }
    }

    private fun maskCard(card: String): String {
        val digits = card.filter { it.isDigit() }
        if (digits.length < 4) return "****"
        val last4 = digits.takeLast(4)
        return "**** **** **** $last4"
    }

    private fun approvePayment(orderId: String) {
        Handler(Looper.getMainLooper()).postDelayed({
            val resultIntent = Intent().apply {
                putExtra("TRANSACTION_ID", "TXN_${System.currentTimeMillis()}")
                putExtra("APPROVAL_NUMBER", "APPR_${(1000..9999).random()}")
                putExtra("ORDER_ID", orderId)
            }
            setResult(Activity.RESULT_OK, resultIntent)
            finish()
        }, 2000)
    }

    private fun cancelPayment() {
        setResult(Activity.RESULT_CANCELED)
        finish()
    }

    private fun failPayment() {
        val resultIntent = Intent().apply {
            putExtra("ERROR_CODE", "E001")
            putExtra("ERROR_MESSAGE", "카드 승인이 거부 되었습니다")
        }
        setResult(Activity.RESULT_FIRST_USER, resultIntent)
        finish()
    }
}

@Composable
fun PaymentScreen(
    amount: String,
    orderId: String,
    productName: String,
    maskedCard: String,
    onApprove: () -> Unit,
    onCancel: () -> Unit,
    onFail: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isProcessing by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "결제 앱",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(40.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer
            )
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                InfoRow(label = "금액", value = "$amount 원")
                Spacer(modifier = Modifier.height(12.dp))
                InfoRow(label = "주문번호", value = orderId)
                Spacer(modifier = Modifier.height(12.dp))
                InfoRow(label = "상품명", value = productName)
                Spacer(modifier = Modifier.height(12.dp))
                // 카드번호(마스킹)
                InfoRow(label = "카드번호", value = maskedCard)
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        if (isProcessing) {
            CircularProgressIndicator()
            Spacer(modifier = Modifier.height(16.dp))
            Text("결제 처리 중...", color = MaterialTheme.colorScheme.primary)
        } else {
            Button(
                onClick = { isProcessing = true; onApprove() },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                )
            ) { Text("✓ 결제 승인", fontSize = 18.sp) }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) { Text("✕ 결제 취소", fontSize = 18.sp) }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onFail,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                )
            ) { Text("결제 실패", fontSize = 18.sp) }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Text("테스트용 결제 앱입니다", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable
fun InfoRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium
        )
    }
}