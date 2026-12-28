# 简日历 SimpleCalendar

一款简洁、轻量的 Android 日历应用，使用 Kotlin + Jetpack Compose 构建。

## 当前功能
- 月视图日历，支持前后月份切换
- 今天快捷返回
- 选择日期并查看当天日程
- 添加日程名称、时间和备注
- 删除日程
- 本地保存日程数据，重启应用后仍保留
- 深色 / 浅色主题切换

## 构建 APK
项目使用 JDK 17、Gradle 8.9 和 Android Gradle Plugin 8.7.3。

在 Android Studio 中打开项目后运行：
```bash
gradle assembleDebug
```

APK 输出位置：
`app/build/outputs/apk/debug/app-debug.apk`

GitHub Actions 会在推送到 main 分支时自动构建 APK，并将其作为 `SimpleCalendar-debug` artifact 上传。也可以在 Actions 页面手动运行 Android APK workflow。

## 最低系统版本
Android 8.0（API 26）及以上。
