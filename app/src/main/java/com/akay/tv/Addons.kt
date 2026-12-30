package com.akay.tv

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Eklentiler sekmesi: şimdilik boş; ek özellikler (modüller) burada kart olarak listelenecek. */
@Composable
fun AddonsScreen() {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🧩", fontSize = 56.sp)
        Spacer(Modifier.height(8.dp))
        Text("Eklentiler", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Ek özellikler burada kart olarak toplanacak. Şimdilik boş.", Modifier.padding(top = 4.dp), color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}
