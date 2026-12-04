# Builds BendEar.apk without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Needs the Android SDK (build-tools 34, platform 34) and a JDK 17.
# Usage: powershell -ExecutionPolicy Bypass -File android\build.ps1
$ErrorActionPreference = 'Stop'
$sdk = "$env:LOCALAPPDATA\Android\Sdk"; $bt = "$sdk\build-tools\34.0.0"; $jar = "$sdk\platforms\android-34\android.jar"
Set-Location $PSScriptRoot

# --- third-party files (downloaded once, checked by SHA-256) ---
$deps = @(
  @{ n = 'yamnet.tflite'; u = 'https://storage.googleapis.com/mediapipe-models/audio_classifier/yamnet/float32/latest/yamnet.tflite';
     h = '4d8b4a53282dc83ef04e3e7dbc4fbc98082e34e44ed798e16c3a0cdd4c584faf' },
  @{ n = 'tensorflow-lite-2.16.1.aar'; u = 'https://repo1.maven.org/maven2/org/tensorflow/tensorflow-lite/2.16.1/tensorflow-lite-2.16.1.aar';
     h = '34b065817e294e7dd3569504e8b9454938ceae453b6a459da54d5f6e45d3c94e' },
  @{ n = 'tensorflow-lite-api-2.16.1.aar'; u = 'https://repo1.maven.org/maven2/org/tensorflow/tensorflow-lite-api/2.16.1/tensorflow-lite-api-2.16.1.aar';
     h = '885b95bc9e47a4aa5cf8e71523aed9b05e397cfef1ea09773f13fea8b649fcee' }
)
New-Item -ItemType Directory -Force deps | Out-Null
foreach ($d in $deps) {
  $p = "deps\$($d.n)"
  if (-not (Test-Path $p)) { Write-Host "Downloading $($d.n)"; Invoke-WebRequest -UseBasicParsing $d.u -OutFile $p }
  if ((Get-FileHash -Algorithm SHA256 $p).Hash.ToLower() -ne $d.h) { Remove-Item $p; throw "$($d.n): checksum mismatch, deleted" }
}

Remove-Item -Recurse -Force build -ErrorAction SilentlyContinue
# PC test of the stereo check and left/right maths before packaging.
New-Item -ItemType Directory build\jtest | Out-Null
& javac -d build\jtest src\com\faiz\bendear\Fft.java src\com\faiz\bendear\Direction.java test\DirectionTest.java; if ($LASTEXITCODE) { throw 'javac test' }
& java -cp build\jtest com.faiz.bendear.DirectionTest | Select-Object -Last 1; if ($LASTEXITCODE) { throw 'direction tests failed' }
New-Item -ItemType Directory build\res, build\classes, build\dex, build\assets, build\libs, build\aar1, build\aar2, build\apkroot | Out-Null
Copy-Item deps\yamnet.tflite build\assets\
Push-Location build\aar1; & jar xf ..\..\deps\tensorflow-lite-2.16.1.aar; Pop-Location
Push-Location build\aar2; & jar xf ..\..\deps\tensorflow-lite-api-2.16.1.aar; Pop-Location
Copy-Item build\aar1\classes.jar build\libs\tflite.jar
Copy-Item build\aar2\classes.jar build\libs\tflite-api.jar
foreach ($abi in 'arm64-v8a', 'armeabi-v7a', 'x86_64') {
  New-Item -ItemType Directory -Force build\apkroot\lib\$abi | Out-Null
  Copy-Item build\aar1\jni\$abi\libtensorflowlite_jni.so build\apkroot\lib\$abi\
}

& "$bt\aapt2.exe" compile --dir res -o build\res\res.zip; if ($LASTEXITCODE) { throw 'aapt2 compile' }
& "$bt\aapt2.exe" link -o build\unsigned.apk -I $jar --manifest AndroidManifest.xml -A build\assets -0 tflite build\res\res.zip --java build\gen; if ($LASTEXITCODE) { throw 'aapt2 link' }

$cp = "$jar;build\libs\tflite.jar;build\libs\tflite-api.jar"
$src = (Get-ChildItem -Recurse src, build\gen -Filter *.java).FullName
& javac -encoding UTF-8 --release 8 -nowarn -cp $cp -d build\classes $src; if ($LASTEXITCODE) { throw 'javac' }
$classes = (Get-ChildItem -Recurse build\classes -Filter *.class).FullName
& "$bt\d8.bat" --release --min-api 26 --lib $jar --output build\dex $classes build\libs\tflite.jar build\libs\tflite-api.jar; if ($LASTEXITCODE) { throw 'd8' }

Copy-Item build\dex\classes*.dex build\apkroot\
Push-Location build\apkroot; & jar uf ..\unsigned.apk (Get-ChildItem -Name classes*.dex) lib; Pop-Location
& "$bt\zipalign.exe" -f -p 4 build\unsigned.apk build\aligned.apk; if ($LASTEXITCODE) { throw 'zipalign' }

# Local signing key (created once, kept out of git, so updates install over the old app).
if (-not (Test-Path bendear.keystore)) {
  & keytool -genkeypair -keystore bendear.keystore -alias bendear -keyalg RSA -keysize 2048 -validity 10000 -storepass bendear -keypass bendear -dname "CN=BendEar"
}
New-Item -ItemType Directory -Force ..\release | Out-Null
& "$bt\apksigner.bat" sign --ks bendear.keystore --ks-pass pass:bendear --out ..\release\BendEar.apk build\aligned.apk; if ($LASTEXITCODE) { throw 'apksigner' }
"Built: $((Resolve-Path ..\release\BendEar.apk).Path) ($([math]::Round((Get-Item ..\release\BendEar.apk).Length/1MB,1)) MB)"
