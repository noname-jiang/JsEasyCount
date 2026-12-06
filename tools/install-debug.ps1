# 安装 debug 包到真机（绕开 Android 17 的「开发者身份未验证」确认页）
# 用法：powershell -File tools\install-debug.ps1 [-Serial 3B164B019DU00000] [-Launch]
param(
    [string]$Serial = "3B164B019DU00000",
    [switch]$Launch,
    [string]$Apk = "$PSScriptRoot\..\app\build\outputs\apk\debug\app-debug.apk",
    [string]$Adb = "D:\ProgramData\AndroidStudio\SDK\platform-tools\adb.exe"
)

$ErrorActionPreference = "Stop"
$remote = "/data/local/tmp/jseasycount.apk"

Write-Host "推送 $Apk"
& $Adb -s $Serial push $Apk $remote | Out-Null

Write-Host "安装（pm install，无需手动确认）"
$out = & $Adb -s $Serial shell "pm install -r $remote"
Write-Host $out
if ($out -notmatch "Success") { throw "安装失败：$out" }

# 系统会弹一个「安装完成」页，直接返回关掉
& $Adb -s $Serial shell input keyevent KEYCODE_BACK | Out-Null

if ($Launch) {
    & $Adb -s $Serial shell am start -n com.jseasycount/.ui.MainActivity | Out-Null
}

Write-Host "完成"
