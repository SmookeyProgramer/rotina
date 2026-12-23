# Rotina

O desktop do Windows está em Rust na pasta `windows`. Para compilar e testar, use `windows\Compilar.ps1 -SemRede -Verificar` com o cache local. Os pacotes ficam em `windows/dist`.

Guilherme retomou explicitamente o Android em Rust. O novo aplicativo fica em `mobile` e compartilha o código Rust da agenda com o Windows. Preserve os módulos anteriores `android` e `core` como referência. Compile e teste com dados fictícios, mantendo as agendas pessoais fora dos ensaios.

Para o Android, use `mobile\Compilar.ps1 -SemRede`, `mobile\Testar-Ponte.ps1` e `mobile\Verificar-Apk.ps1`. O APK fica em `mobile/dist`. O script da raiz `Compilar Android.ps1` pertence à versão Java anterior.
