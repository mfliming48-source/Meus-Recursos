# Meus Recursos — Android nativo (Kotlin)

Aplicação Android nativa baseada nos ficheiros web fornecidos (`app.js`, `mentor.js`, `index.html` e `style.css`). O projecto usa Jetpack Compose, Firebase Authentication e Cloud Firestore.

## O que já está incluído

- Login e criação de conta por email/palavra-passe e recuperação de palavra-passe.
- Resumo financeiro mensal em MZN.
- Registo e remoção de ganhos/despesas, com categoria, data e projecto.
- Mentor financeiro local baseado nas regras e intenções do `mentor.js`.
- Metas de poupança e lançamento de poupança associado à meta.
- Categorias e limites mensais.
- Movimentos recorrentes e lançamento idempotente por recorrente/mês.
- Resumo de projectos.
- Exportação de relatório PDF e movimentos CSV através do menu de partilha Android.
- Sincronização em tempo real pelo Firestore.

## Configuração Firebase

O ficheiro `app/google-services.json` foi incluído a partir do ficheiro Firebase fornecido anteriormente. O projecto Firebase identificado é `recursos-14652` e o package Android é `mz.meusrecursos`.

1. Na Firebase Console, confirme que a aplicação Android está registada com o package `mz.meusrecursos`.
2. Active **Authentication → Sign-in method → Email/Password**.
3. Crie/active a base **Cloud Firestore**.
4. Publique as regras do ficheiro `firestore.rules` no separador Firestore → Rules.
5. Para autenticação Google, active o fornecedor Google e configure os OAuth Client IDs SHA-1/SHA-256 da aplicação. O botão Google não foi activado nesta primeira versão porque o `google-services.json` fornecido não contém `oauth_client`.

## Como gerar o APK sem Android Studio (GitHub Actions)

O ambiente de execução desta entrega não tem Android SDK nem acesso à Internet para descarregar o Gradle/Android SDK. Por isso, não foi possível compilar e validar um APK binário aqui. O projecto inclui um workflow que compila o APK automaticamente nos servidores GitHub.

1. Crie um repositório GitHub chamado `meus-recursos-android`.
2. Extraia este ZIP e carregue **todo o conteúdo** da pasta para a raiz do repositório (incluindo `.github/workflows`).
3. Faça `Commit changes`.
4. Abra o separador **Actions** no GitHub. Execute **Build Android APK** (ou aguarde a execução automática após o push).
5. Quando terminar com sucesso, abra a execução e descarregue o artefacto **Meus-Recursos-Android-APK**.
6. Extraia o artefacto e instale `app-debug.apk` no Android. Se necessário, autorize a instalação de aplicações desta origem nas definições do telefone.

## Compilar localmente (opcional)

Requer JDK 17, Android SDK (API 35) e Gradle 8.9 ou superior. Na pasta do projecto execute:

```bash
gradle assembleDebug
```

O APK de depuração será criado em `app/build/outputs/apk/debug/app-debug.apk`.

## Estrutura de dados Firestore

Todos os dados pessoais ficam isolados por UID:

- `users/{uid}/transacoes`
- `users/{uid}/categorias`
- `users/{uid}/metas`
- `users/{uid}/recorrentes`

As regras incluídas restringem leitura e escrita ao utilizador autenticado correspondente ao UID.

## Notas desta versão

- O mentor é um interpretador local por regras, tal como a Fase 1 do código JavaScript recebido; não chama uma IA externa.
- A autenticação Google requer configuração OAuth adicional na Firebase Console.
- Esta entrega contém o projecto-fonte e workflow de compilação; não contém um APK pré-compilado.
