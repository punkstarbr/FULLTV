# Publicação manual

O FullTV **não publica releases por GitHub Actions**. O workflow privilegiado de release foi removido; os workflows restantes fazem testes/análise ou publicam a documentação, sem permissão para anexar APKs a uma release.

## Preparar a release

1. Atualize `versionCode` e `versionName` em `app/build.gradle.kts`; o `versionCode` deve aumentar em toda versão.
2. Use JDK 17, Gradle Wrapper 8.13, AGP 8.13.2, Kotlin 2.3.20 e Python 3.11 para o Chaquopy. Conscrypt 2.8.0 é dependência `testRuntimeOnly` para Robolectric/Linux ARM64; não é empacotado no APK.
3. Rode os testes Python isolados e, somente depois, os testes/builds Android relevantes:

   ```bash
   python3 -m unittest discover -s tools -p 'test_*.py'
   PYTHONPATH=app/src/main/python python3 -m unittest discover -s app/src/test/python -p 'test_*.py'
       ./gradlew --no-daemon clean :app:testDebugUnitTest :app:assembleDebug :app:lintVitalRelease :app:assembleRelease
   ```

4. O `assembleRelease` exige `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` e `RELEASE_CERT_SHA256` (64 dígitos hexadecimais); não há fallback automático para o keystore debug. As v0.11.38/code50, v0.11.40/code52, v0.11.45/code57 a v0.11.47/code59 e v0.11.49/code61 são somente APKs locais de teste. As v0.11.39/code51 e v0.11.41/code53 receberam autorizações públicas únicas em datas anteriores. O proprietário autorizou especificamente publicar v0.11.42/code54, v0.11.43/code55 e v0.11.44/code56 com o mesmo certificado legado para preservar a atualização in-app; o advisory lxml GHSA-vfmq-68hx-4jfw/CVE-2026-41066 permanece aberto e a mitigação no parser continua ativa. Em 2026-11-21, a v0.11.48/code60 recebeu autorização pública única, limitada ao commit/push do conjunto pendente, tag/GitHub Release `v0.11.48` e seus cinco APKs, checksums e notas. A autorização inicial da .49/code61 cobre seu APK local; a autorização adicional de 2026-11-21 cobre commit/push do código-fonte para `main`, sem tag, GitHub Release ou upload de APKs. Em 2026-11-25 foi autorizada a publicação pública única da v0.11.50/code62 com o certificado legado, após o build local; o escopo inclui commit/push do código-fonte, tag/GitHub Release v0.11.50 e somente APK universal + SHA256SUMS.txt. As notas devem dizer que API 25 não foi testado fisicamente e não afirmar segurança nessa API. As autorizações locais .45, .46 e .47 permitem somente os APKs correspondentes. Em 2026-12-05, a autorização pública única da v0.11.53/code65 cobre commit/push para `main`, tag e GitHub Release, cinco APKs (universal e quatro ABIs) e SHA256SUMS.txt, assinados com o certificado legado indicado; o erro separado de áudio não faz parte desta release. A frase sobre versões posteriores descreve o escopo da .53 naquele momento; o pedido posterior de lançar o hotfix de áudio autorizou especificamente a v0.11.54/code66, conforme a seção de assinatura abaixo. Não coloque keystore, senhas ou tokens no repositório, em logs ou em uma pull request.
5. Verifique package, versão, SDK mínimo, ABIs e certificado com `apkanalyzer`/`apksigner`. Compare o SHA-256 do certificado com a última release que os usuários instalaram. Se o certificado mudar, o Android não atualizará por cima da instalação atual.
6. Copie o APK universal e os APKs de ABI para uma pasta vazia e gere `SHA256SUMS.txt` com os cinco assets. O universal, `FullTV-<versão>-universal.apk`, é obrigatório como ponte para versões antigas do atualizador; os assets ABI seguem `FullTV-<versão>-<abi>.apk`. O atualizador novo escolhe a primeira ABI compatível e usa o universal como fallback. O APK debug é opcional e tem package separado:

   ```bash
   sha256sum FullTV-<versão>-universal.apk \
     FullTV-<versão>-arm64-v8a.apk \
     FullTV-<versão>-armeabi-v7a.apk \
     FullTV-<versão>-x86.apk \
     FullTV-<versão>-x86_64.apk > SHA256SUMS.txt
   gh release create v<versão> \
     FullTV-<versão>-universal.apk \
     FullTV-<versão>-arm64-v8a.apk \
     FullTV-<versão>-armeabi-v7a.apk \
     FullTV-<versão>-x86.apk \
     FullTV-<versão>-x86_64.apk \
     SHA256SUMS.txt \
     --repo punkstarbr/FULLTV \
     --title "FullTV v<versão>" \
     --notes-file release-notes.md
   ```

Não reutilize uma tag existente nem publique um APK sem validar o certificado e os hashes. O atualizador exige asset canônico, digest SHA-256, package/version esperados e certificado igual ao app instalado.

## Assinatura e compatibilidade

As releases públicas `v0.11.22` a `v0.11.37` usam o certificado legado Android Debug `01ad68a30d48753a4909ce350ddfd98ec5a30af684c2efd54955184caac69b91`. A v0.11.38/code50, v0.11.40/code52 e v0.11.45/code57 a v0.11.47/code59 têm autorização somente para builds locais de teste. A v0.11.49/code61 foi autorizada como APK local e, separadamente, para commit/push do código-fonte para `main`, sem tag, GitHub Release ou upload de APK. A v0.11.50/code62 recebeu autorização pública única em 2026-11-25 para commit/push do código-fonte e release v0.11.50 com somente APK universal e SHA256SUMS.txt; a release deve registrar que API 25 não foi testado fisicamente e não pode ser descrito como seguro nessa API. Em 2026-11-10, o proprietário autorizou especificamente a publicação pública da v0.11.39/code51 e gerar localmente a v0.11.40/code52. Em 2026-11-11, autorizou a publicação pública da v0.11.41/code53 com o advisory lxml mantido aberto. Em 2026-11-12, autorizou especificamente a publicação pública da v0.11.42/code54 e da v0.11.43/code55; em 2026-11-16, autorizou a v0.11.44/code56, todas assinadas com o mesmo certificado legado para preservar a atualização por cima das instalações anteriores. Em 2026-11-21, autorizou a publicação pública única da v0.11.48/code60 e gerar localmente a v0.11.49/code61. O verificador aceita essas exceções exatas com `FULLTV_ALLOW_LEGACY_COMPAT_SIGNING=1`; não há autorização para outras combinações ou versões posteriores. Em 2026-12-05, foi autorizada uma única release pública v0.11.53/code65 com o certificado legado, sem a correção de áudio. Em pedido posterior no mesmo dia, o proprietário autorizou uma única release pública v0.11.54/code66 com o mesmo certificado para o hotfix de áudio; o escopo inclui commit/push para `main`, tag/GitHub Release e os cinco APKs com `SHA256SUMS.txt` e notas. Essa autorização só vale para a .54, não para versões futuras. O certificado é fraco/compartilhado e não é assinatura de produção, portanto F3 permanece um risco conhecido.

Depois das exceções públicas únicas `v0.11.39/code51`, `v0.11.41/code53`, `v0.11.42/code54`, `v0.11.43/code55`, `v0.11.44/code56`, `v0.11.48/code60`, `v0.11.50/code62`, `v0.11.51/code63`, `v0.11.52/code64`, `v0.11.53/code65` e `v0.11.54/code66`, releases públicas futuras precisam de uma chave de produção ou de um plano de migração validado e de autorização específica. As autorizações locais da v0.11.40/code52 e v0.11.45/code57 a v0.11.47/code59 não permitem criar GitHub Release, tag ou publicação. A autorização específica da v0.11.49/code61 para commit/push cobre somente o código-fonte em `main`; não cobre tag, GitHub Release nem upload dos APKs. A autorização de publicação da .50 é única e não se estende a versões futuras; a autorização da .49 para APK local também não cobre publicação. A autorização da v0.11.48/code60 cobre commit/push do conjunto pendente e a tag/GitHub Release pública dessa versão, com seus cinco APKs, checksums e notas. Não crie nem invente uma chave para contornar o bloqueio, e não publique APK release assinado com um certificado diferente do instalado sem planejar a migração: o Android pode rejeitar a atualização e a reinstalação manual pode perder dados locais.

Para uma release real, forneça as variáveis de ambiente por um gerenciador de segredos ou shell privado, nunca por argumentos da linha de comando que possam aparecer no histórico:

```bash
export KEYSTORE_PATH=/caminho/fora-do-repositorio/fulltv-release.jks
export KEYSTORE_PASSWORD='...'
export KEY_ALIAS='...'
export KEY_PASSWORD='...'
export RELEASE_CERT_SHA256='fingerprint-SHA256-em-64-hex'
```

O fingerprint deve ser o certificado público do alias de produção e será incorporado ao APK para que o atualizador aceite somente a mesma âncora. A antiga release assinada com debug não é uma âncora de produção aceitável para builds novos; instalações baseadas nela podem exigir migração manual/reinstalação, com risco de perda dos dados locais. Planeje e comunique essa transição antes de publicar.

O APK `debug` usa outro `applicationId` (`app.fulltv.debug`) e pode coexistir com o app release. Nunca o publique como atualização do app release.

## Wheelhouse Chaquopy

Antes de cada instalação Chaquopy, `verifyChaquopyWheelHashes` limpa e recria `app/build/chaquopy-wheelhouse/`, baixa as wheels travadas para as quatro ABIs, verifica seus bytes com SHA-256 e grava um manifesto. Logo antes da instalação, `verifyChaquopyWheelhouse` recalcula os hashes dos mesmos arquivos; o pip usa essa pasta com `--no-index`, `--find-links`, `--only-binary=:all:` e `--no-deps`, sem um segundo download online. Se a verificação falhar, não force a instalação.

O Streamlink 8.6.3 ainda declara `lxml`; por isso o APK mantém `lxml==5.3.0` enquanto o índice Android oficial não oferece uma wheel cp311 corrigida para as quatro ABIs. O guard `fulltv_lxml_guard.py` e os testes XXE permanecem obrigatórios. Quando a wheel corrigida existir, atualize a versão e todos os hashes em mudança revisada; não silencie o advisory nem invente uma versão.

## Integridade do Gradle Wrapper

O repositório fixa SHA-256 da distribuição Gradle 8.13 em `gradle-wrapper.properties` e mantém o hash oficial do Wrapper JAR em `gradle/wrapper/gradle-wrapper.jar.sha256`. O CI valida esse JAR antes de executar Gradle; confira ambos novamente ao atualizar o Wrapper.
