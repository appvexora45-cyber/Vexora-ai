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
fun LoginScreen(
    error:String?,
    loading:Boolean,
    onLogin:(String,String)->Unit,
    onOAuth:(String)->Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    ScreenFrame {
        Spacer(Modifier.height(20.dp))
        Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.fillMaxWidth()) {
            GlowOrb(size=104.dp); Spacer(Modifier.height(18.dp))
            Text("VEXORA",color=VexoraColors.Cyan,style=MaterialTheme.typography.headlineMedium)
            Text("YOUR AI. YOUR COMMAND.",color=VexoraColors.TextSecondary,fontSize=10.sp,letterSpacing=2.sp)
        }
        Spacer(Modifier.height(30.dp))
        Text("Welcome back",color=VexoraColors.TextPrimary,style=MaterialTheme.typography.headlineMedium)
        Text("Sign in with your VEXORA account.",color=VexoraColors.TextSecondary,style=MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(22.dp))
        OutlinedTextField(email,{email=it},Modifier.fillMaxWidth(),label={Text("Email")},singleLine=true,enabled=!loading,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email),shape=RoundedCornerShape(14.dp))
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(password,{password=it},Modifier.fillMaxWidth(),label={Text("Password")},singleLine=true,enabled=!loading,visualTransformation=PasswordVisualTransformation(),shape=RoundedCornerShape(14.dp))
        if(error!=null){Spacer(Modifier.height(10.dp));Text(error,color=VexoraColors.Error,style=MaterialTheme.typography.bodySmall)}
        Spacer(Modifier.height(18.dp))
        VexoraPrimaryButton(if(loading)"PLEASE WAIT…" else "SIGN IN", {onLogin(email.trim(),password)}, enabled=!loading&&email.contains("@")&&password.length>=6)
        Spacer(Modifier.height(14.dp))
        OutlinedButton(onClick={onOAuth("google")},enabled=!loading,modifier=Modifier.fillMaxWidth().height(50.dp),shape=RoundedCornerShape(14.dp)){Text("Continue with Google")}
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick={onOAuth("github")},enabled=!loading,modifier=Modifier.fillMaxWidth().height(50.dp),shape=RoundedCornerShape(14.dp)){Text("Continue with GitHub")}
        Spacer(Modifier.height(24.dp))
        Text("SECURE SUPABASE AUTH • ENCRYPTED SESSION",Modifier.align(Alignment.CenterHorizontally).padding(bottom=18.dp),color=VexoraColors.TextSecondary,fontSize=9.sp,letterSpacing=1.sp)
    }
}
