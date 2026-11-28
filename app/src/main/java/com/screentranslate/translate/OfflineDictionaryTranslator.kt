package com.screentranslate.translate

import com.screentranslate.core.Language

/**
 * 离线词典翻译器（演示/兜底）。
 *
 * 内置一小段常用 UI 词条（英文/日文 -> 中文）。用于：
 *  1. 无 API Key、无网络、ML Kit 模型未下载时的最后兜底；
 *  2. 演示离线处理、不依赖任何外部服务的形态。
 *
 * 对不在词典内的文本返回 null（上层可保留原文或跳过）。
 */
class OfflineDictionaryTranslator : Translator {
    override val id = "offline-dict"

    override suspend fun translate(text: String, sourceLang: Language, targetLang: Language): String? {
        val key = text.trim().lowercase()
        return when (sourceLang) {
            Language.EN -> enDict[key]
            Language.JA -> jaDict[key] ?: jaDict[text.trim()]
            else -> null
        }
    }

    private val enDict = mapOf(
        "settings" to "设置",
        "back" to "返回",
        "next" to "下一步",
        "cancel" to "取消",
        "ok" to "确定",
        "confirm" to "确认",
        "save" to "保存",
        "delete" to "删除",
        "edit" to "编辑",
        "search" to "搜索",
        "share" to "分享",
        "send" to "发送",
        "close" to "关闭",
        "open" to "打开",
        "login" to "登录",
        "logout" to "退出登录",
        "sign in" to "登录",
        "sign up" to "注册",
        "password" to "密码",
        "username" to "用户名",
        "email" to "邮箱",
        "welcome" to "欢迎",
        "loading" to "加载中…",
        "retry" to "重试",
        "more" to "更多",
        "done" to "完成",
        "home" to "首页",
        "profile" to "我的",
        "message" to "消息",
        "notifications" to "通知"
    )

    private val jaDict = mapOf(
        "設定" to "设置",
        "戻る" to "返回",
        "次へ" to "下一步",
        "キャンセル" to "取消",
        "確定" to "确定",
        "確認" to "确认",
        "保存" to "保存",
        "削除" to "删除",
        "編集" to "编辑",
        "検索" to "搜索",
        "共有" to "分享",
        "送信" to "发送",
        "閉じる" to "关闭",
        "開く" to "打开",
        "ログイン" to "登录",
        "ログアウト" to "退出登录",
        "パスワード" to "密码",
        "メール" to "邮箱",
        "ようこそ" to "欢迎",
        "読み込み中" to "加载中…",
        "再試行" to "重试",
        "もっと見る" to "更多",
        "完了" to "完成",
        "ホーム" to "首页",
        "通知" to "通知"
    )
}
