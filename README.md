# Mattaatta — app Android (Kotlin + motor Rust)

A `MainActivity` (GameActivity) corre o motor Rust/egui (`../src`, que dá origem a `libgestor_clientes_mensagens.so`). O Kotlin trata do que só o Android faz:
- identificação (impressão digital, rosto ou PIN): `BiometricPrompt`;
- cofre de chaves: `KeyStoreBridge`, com AES-256-GCM no Android Keystore;
- leitura do QR de emparelhamento: Google Code Scanner, sem permissão de câmara;
- galeria: Photo Picker, sem permissões;
- exportação de dados: seletor de ficheiros do sistema;
- leitura em voz alta: `TextToSpeech`.

O contrato da ponte JNI está em `NativeBridge.kt`. Os nomes dos métodos têm de coincidir com `android_native` e com os `Java_com_mattaatta_*` em `../src/lib.rs`.

## Compilar (debug)
1. Gerar o `.so` (na pasta `app/`):
   ```bash
   cargo install cargo-ndk
   rustup target add aarch64-linux-android
   cargo ndk -t arm64-v8a -o android-kotlin/app/src/main/jniLibs build --release --lib
   ```
2. Abrir `app/android-kotlin/` no Android Studio, fazer Sync e depois Run ▶.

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
3. `./gradlew assembleRelease` (ou `bundleRelease` para a Play Store). O R8 encolhe e ofusca o código Kotlin; as classes chamadas pelo Rust estão protegidas em `app/proguard-rules.pro`.

Na CI (`.github/workflows/ci.yml`), a assinatura vem dos secrets `MATTAATTA_KEYSTORE_B64`, `MATTAATTA_KEYSTORE_PASSWORD`, `MATTAATTA_KEY_ALIAS` e `MATTAATTA_KEY_PASSWORD`. Sem eles, gera um APK de release sem assinatura.

> **Nota sobre ferramentas:** com o AGP 8.5.2 e o JDK 25 do Android Studio, a tarefa `lintVitalAnalyzeRelease` falha com o erro "25.0.3". O código não tem culpa: o lint não reconhece a versão do JDK. A solução é atualizar o Android Gradle Plugin (Android Studio → AGP Upgrade Assistant) ou usar o JDK 17/21. Até lá, use `-x lintVitalAnalyzeRelease`.

## Verificar tudo
Da raiz do repositório: `bash app/scripts/check.sh`. Corre os testes Rust, os testes da função, as regras do Firebase e o fluxo completo de emparelhamento nos emuladores, e a build Android.

Veja também: `../firebase/README.md` (servidor) e `../PRIVACY.md` (política de privacidade).
