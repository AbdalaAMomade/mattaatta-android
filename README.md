# Mattaatta — app Android (Kotlin + Jetpack Compose)

Aplicativo Android nativo em Kotlin com Jetpack Compose, Room e Firebase:
- identificação (impressão digital, rosto ou PIN): `BiometricPrompt`;
- cofre de chaves: `KeyStoreBridge`, com AES-256-GCM no Android Keystore;
- leitura do QR de emparelhamento: Google Code Scanner, sem permissão de câmara;
- galeria: Photo Picker, sem permissões;
- leitura em voz alta: `TextToSpeech`.

## Compilar (debug)
1. Abrir `app/android-kotlin/` no Android Studio, fazer Sync e depois Run ▶, ou via linha de comando:
   ```bash
   ./gradlew assembleDebug
   ```

## Release (Play Store)
1. Criar **uma vez** a chave de assinatura e **guardar uma cópia num local seguro**. Se a perder, não pode atualizar a app:
   ```bash
   keytool -genkeypair -v -keystore mattaatta-release.jks -alias mattaatta \
     -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Criar `app/android-kotlin/keystore.properties`. Está no `.gitignore` e **nunca deve ser enviado para o repositório**:
   ```properties
   storeFile=../caminho/para/mattaatta-release.jks
   storePassword=...
   keyAlias=mattaatta
   keyPassword=...
   ```
3. `./gradlew assembleRelease` (ou `bundleRelease` para a Play Store). O R8 encolhe e ofusca o código Kotlin.

Na CI (`.github/workflows/ci.yml`), a assinatura vem dos secrets `MATTAATTA_KEYSTORE_B64`, `MATTAATTA_KEYSTORE_PASSWORD`, `MATTAATTA_KEY_ALIAS` e `MATTAATTA_KEY_PASSWORD`. Sem eles, gera um APK de release sem assinatura.

> **Nota sobre ferramentas:** com o AGP 8.5.2 e o JDK 25 do Android Studio, a tarefa `lintVitalAnalyzeRelease` falha com o erro "25.0.3". O código não tem culpa: o lint não reconhece a versão do JDK. A solução é atualizar o Android Gradle Plugin (Android Studio → AGP Upgrade Assistant) ou usar o JDK 17/21. Até lá, use `-x lintVitalAnalyzeRelease`.

## Verificar tudo
Da raiz do repositório: `bash app/scripts/check.sh`. Corre os testes da função Firebase, as regras do Firebase e a compilação Android.

Veja também: `../firebase/README.md` (servidor) e `../PRIVACY.md` (política de privacidade).
