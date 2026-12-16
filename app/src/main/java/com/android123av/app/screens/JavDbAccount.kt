package com.android123av.app.screens

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.webkit.WebSettings
import android.webkit.WebView

/**
 * JavDB 官方账号登录态：只保存官网页面上显示的账号名（不收集密码），
 * 供设置页与 JavDB 站点主页显示「已登录：账号名」确认登录成功。
 */
object JavDbAccountStore {
    private const val PREF = "javdb_account"
    private const val KEY_NAME = "account_name"

    fun name(context: Context): String =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_NAME, "").orEmpty()

    fun save(context: Context, name: String) {
        if (name.isBlank()) return
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY_NAME, name.trim()).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().remove(KEY_NAME).apply()
    }
}

/**
 * 登录检测 JS：在 JavDB 官网页面执行。仍有密码框=未登录；
 * 出现登出链接或用户链接=已登录，并尽量提取导航栏显示的账号名。
 * 返回 JSON 字符串 {logged:Boolean, name:String}。
 */
const val JAVDB_ACCOUNT_JS = """
(function(){
  if(document.querySelector('input[type=password]'))
    return JSON.stringify({logged:false,name:''});
  var logout=!!document.querySelector(
    'a[href*="logout"],form[action*="logout"],a[href*="sign_out"]');
  var skip=/^(登入|登录|註冊|注册|收藏|想看|看過|看过|我的|個人|个人|設定|设置|首頁|首页|排行榜|類別|类别|演員|演员|片商|login|sign up|logout|登出|退出)$/i;
  var name='';
  var links=document.querySelectorAll(
    '.navbar a[href*="/users/"],header a[href*="/users/"],a[href*="/users/"]');
  for(var i=0;i<links.length&&!name;i++){
    var a=links[i], href=a.href||'';
    if(/favorite|collection|want|watched|login|register/.test(href)) continue;
    var t=(a.innerText||'').replace(/\s+/g,' ').trim();
    if(t&&t.length<=30&&!skip.test(t)) name=t;
    if(!name){
      var img=a.querySelector('img');
      var alt=img?(img.alt||'').trim():'';
      if(alt&&alt.length<=30&&!skip.test(alt)) name=alt;
    }
  }
  if(!name){
    var navImgs=document.querySelectorAll('.navbar img[alt],header img[alt]');
    for(var j=0;j<navImgs.length&&!name;j++){
      var alt2=(navImgs[j].alt||'').trim();
      if(alt2&&alt2.length<=30&&!/javdb|logo/i.test(alt2)&&!skip.test(alt2)) name=alt2;
    }
  }
  if(!name){
    var cm=(document.cookie||'').match(/(?:username|user_name|nickname)=([^;]+)/i);
    if(cm){ try{ name=decodeURIComponent(cm[1]).trim(); }catch(e){ name=cm[1].trim(); } }
    if(name.length>30) name='';
  }
  return JSON.stringify({logged:logout||!!name,name:name});
})()
"""

/**
 * 强制亮色渲染：系统/小米深色模式下 WebView 的 forceDark 算法变暗会把
 * JavDB 登录页整页压成黑屏（真机反馈），官网本身是亮色页，必须关掉。
 * 同时注入 color-scheme=light 并清掉站点可能存下的暗色主题标记。
 */
fun WebView.forceLightRendering() {
    // API 33+ forceDark 已废弃，算法变暗由系统夜模式驱动：
    // 仅设 FORCE_DARK_OFF 在小米深色模式下不生效（v1.1.9 真机仍黑屏）。
    @Suppress("DEPRECATION")
    settings.forceDark = WebSettings.FORCE_DARK_OFF
    // androidx.webkit WebSettingsCompat.setAlgorithmicDarkeningAllowed(false)
    // 反射调用，避免新增依赖；类不存在时靠下方亮色 Context 兜底。
    runCatching {
        val compat = Class.forName("androidx.webkit.WebSettingsCompat")
        val features = Class.forName("androidx.webkit.WebViewFeature")
        val supported = features.getMethod("isFeatureSupported", String::class.java)
            .invoke(null, "ALGORITHMIC_DARKENING") as Boolean
        if (supported) {
            compat.getMethod(
                "setAlgorithmicDarkeningAllowed",
                WebSettings::class.java, Boolean::class.javaPrimitiveType
            ).invoke(null, settings, false)
        }
    }
    setBackgroundColor(AndroidColor.WHITE)
}

/**
 * 亮色 Context：把 uiMode 夜模式位清掉再建 WebView，算法变暗无从触发。
 * JavDB 登录/网页版必须用它建 WebView（全程亮色）。
 */
fun Context.lightModeContext(): Context {
    val config = Configuration(resources.configuration)
    config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
        Configuration.UI_MODE_NIGHT_NO
    return ContextWrapper(createConfigurationContext(config))
}

const val FORCE_LIGHT_JS = """
(function(){
  try{
    var m=document.querySelector('meta[name="color-scheme"]');
    if(!m){ m=document.createElement('meta'); m.name='color-scheme';
      (document.head||document.documentElement).appendChild(m); }
    m.content='light only';
    document.documentElement.style.colorScheme='light';
    document.documentElement.removeAttribute('data-theme');
    document.documentElement.classList.remove('dark','dark-mode','theme-dark');
    if(document.body){
      document.body.classList.remove('dark','dark-mode','theme-dark');
      document.body.removeAttribute('data-theme');
    }
    var st=document.getElementById('force-light-style');
    if(!st){ st=document.createElement('style'); st.id='force-light-style';
      (document.head||document.documentElement).appendChild(st); }
    st.textContent='html,body{background:#fff!important;color:#111!important;'+
      'color-scheme:light only!important}'+
      '.navbar,.section,.box,.card,.panel{background-color:#fff!important}';
    try{
      ['theme','darkMode','dark_mode','color-scheme'].forEach(function(k){
        var v=localStorage.getItem(k);
        if(v&&/dark/i.test(v)) localStorage.setItem(k,'light');
      });
    }catch(e){}
  }catch(e){}
  return 'ok';
})()
"""
