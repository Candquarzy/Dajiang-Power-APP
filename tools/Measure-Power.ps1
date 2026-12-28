param(
    [string]$Serial,
    [ValidateRange(1,120)][int]$Count = 10
)
$ErrorActionPreference = 'Stop'
if (-not $Serial) {
    $phones = @(adb devices | ForEach-Object {
        if ($_ -match '^(\S+)\s+device$') { $Matches[1] }
    })
    if ($phones.Count -ne 1) { throw 'Specify one connected device with -Serial.' }
    $Serial = $phones[0]
}
function Invoke-PhoneCommand {
    param([string[]]$Arguments)
    $out = adb -s $Serial shell @Arguments
    if ($LASTEXITCODE -ne 0) { throw 'ADB failed. Check the device and cable.' }
    $out
}
foreach ($package in 'io.github.powerlite.debug','io.github.powerlite.reader') {
    if (-not (Invoke-PhoneCommand @('pm','path',$package))) { throw "Install $package first." }
}
$focus = Invoke-PhoneCommand @('dumpsys','window')
if (-not ($focus | Select-String 'mCurrentFocus=.*com\.dji\.home/')) {
    throw 'Open the DJI Home Power 1000 V2 input or output tab first.'
}
$sent = 0
adb -s $Serial shell am instrument -w -e count $Count io.github.powerlite.reader/.Meter |
    ForEach-Object {
        if ($_ -match 'INSTRUMENTATION_RESULT: sent=(\d+)') { $sent = [int]$Matches[1] }
        if ($_ -match '^\[DJI Power') { Write-Output "$(Get-Date -Format HH:mm:ss)  $_" }
    }
if ($LASTEXITCODE -ne 0) { throw 'Sampling stopped. Check ADB connectivity.' }
if ($sent -gt 0) {
    Write-Output "Sent $sent sample(s) to Power Lite."
    Start-Sleep -Milliseconds 700
    $focus = Invoke-PhoneCommand @('dumpsys','window')
    if ($focus | Select-String 'mCurrentFocus=.*com\.dji\.home/') {
        Invoke-PhoneCommand @('am','start','-n','io.github.powerlite.debug/io.github.powerlite.MainActivity')
    }
} else {
    throw 'No compatible readings. Check the language, model, online status and active page.'
}
