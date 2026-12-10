package com.vexora.assistant.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexora.assistant.core.theme.*

@Composable
fun LoginScreen(onContinue:()->Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    ScreenFrame {
        Spacer(Modifier.weight(.5f))
        Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.fillMaxWidth()) {
            GlowOrb(size=104.dp); Spacer(Modifier.height(18.dp))
            Text("VEXORA",color=VexoraColors.Cyan,style=MaterialTheme.typography.headlineMedium)
            Text("YOUR AI. YOUR COMMAND.",color=VexoraColors.TextSecondary,fontSize=10.sp,letterSpacing=2.sp)
        }
        Spacer(Modifier.height(30.dp))
        Text("Welcome back",color=VexoraColors.TextPrimary,style=MaterialTheme.typography.headlineMedium)
        Text("Sign in to enter your personal console.",color=VexoraColors.TextSecondary,style=MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(22.dp))
        OutlinedTextField(email,{email=it},Modifier.fillMaxWidth(),label={Text("Email")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email),shape=RoundedCornerShape(14.dp))
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(password,{password=it},Modifier.fillMaxWidth(),label={Text("Password")},singleLine=true,visualTransformation=PasswordVisualTransformation(),shape=RoundedCornerShape(14.dp))
        Spacer(Modifier.height(18.dp))
        VexoraPrimaryButton("CONTINUE (DEMO)",onContinue,enabled=email.contains("@")&&password.length>=4)
        Spacer(Modifier.height(14.dp))
        OutlinedButton(onClick=onContinue,modifier=Modifier.fillMaxWidth().height(50.dp),shape=RoundedCornerShape(14.dp)){Text("Continue with Google")}
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick=onContinue,modifier=Modifier.fillMaxWidth().height(50.dp),shape=RoundedCornerShape(14.dp)){Text("Continue with GitHub")}
        Spacer(Modifier.weight(1f))
        Text("DEMO UI • NO ACCOUNT OR NETWORK CONNECTION",Modifier.align(Alignment.CenterHorizontally).padding(bottom=18.dp),color=VexoraColors.TextSecondary,fontSize=9.sp,letterSpacing=1.sp)
    }
}
