# Brief para o agente de IA (completar o invólucro Kotlin)

Entregue este ficheiro ao seu agente de IA (ou programador). O lado Kotlin já
está pronto em `app/android-kotlin/`; falta o lado Rust e ligar as chamadas.

## Contexto
- Motor em Rust/egui: `app/src/` (lib `gestor_clientes_mensagens`, cdylib).
- Invólucro Kotlin: `app/android-kotlin/` — `MainActivity : GameActivity` +
  `NativeBridge` com BiometricPrompt, Photo Picker e TextToSpeech.
- Contrato da ponte (já definido em `NativeBridge.kt`):
  - Rust → Kotlin (métodos `@JvmStatic`): `requestBiometric()`, `pickMedia()`,
    `speak(text: String)`.
  - Kotlin → Rust (callbacks `external`): `nativeBiometricResult(ok)`,
    `nativeMediaPicked(uris)`, `nativeTtsDone()`.

## Tarefas
1. **Build GameActivity:** no `app/Cargo.toml`, trocar a feature do winit e do
   eframe de `android-native-activity` para `android-game-activity`
   (ver `README.md`). Manter um `--feature`/perfil para não partir o APK Rust puro.
2. **Chamar o Kotlin a partir do Rust (JNI):** criar helpers que invocam os
   métodos estáticos de `com/mattaatta/NativeBridge` (`requestBiometric`,
   `pickMedia`, `speak` com `(Ljava/lang/String;)V`). Usar o `jni` crate e o
   JavaVM/Activity já guardados em `android_native` (`src/lib.rs`).
3. **Implementar os callbacks Rust** (nomes exatos, `#[no_mangle] extern "system"`):
   - `Java_com_mattaatta_NativeBridge_nativeBiometricResult(env, class, ok: jboolean)`
     → desbloquear o ecrã (`App.locked = false`) se `ok`.
   - `Java_com_mattaatta_NativeBridge_nativeMediaPicked(env, class, uris: jobjectArray)`
     → guardar os URIs e mostrá-los na secção Galeria.
   - `Java_com_mattaatta_NativeBridge_nativeTtsDone(env, class)` → marcar leitura
     terminada.
   Como o egui corre noutra thread, passar os resultados por um canal
   (`std::sync::mpsc`) para `App`, como já se faz com `tw_rx`/`fb_rx`.
4. **Ligar nos sítios certos do egui** (`src/lib.rs` / `src/ui_*.rs`):
   - **Impressão digital:** no ecrã de bloqueio (`draw_lock`), em vez do toque
     simulado, chamar `requestBiometric()` no Android.
   - **Galeria:** na secção Galeria (`ui_gallery`), um botão "Abrir galeria"
     chama `pickMedia()`; mostrar as miniaturas reais dos URIs devolvidos.
   - **Leitura por voz:** na caixa de entrada do cliente (`ui_client`), quando uma
     mensagem deve ser lida com auricular ligado, chamar `speak(textoDecifrado)`
     em vez do indicador animado.
5. Pôr o `.so` em `android-kotlin/app/src/main/jniLibs/arm64-v8a/` via
   `cargo ndk` e correr no Android Studio.

## Já funciona (reutilizar, não refazer)
Persistência, Twilio real, ligação Firebase operador↔cliente, deteção de
auricular por JNI, e toda a UI/dados. Guardar tudo por detrás de `cfg(android)`
para não partir a build de computador (que é verificada automaticamente).
