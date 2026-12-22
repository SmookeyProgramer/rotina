# Rotina

Planejamento pessoal offline em português do Brasil. Um organograma distribui a cota de minutos de cada categoria. O gerador cria blocos de agenda, respeita compromissos fixos e explica o que não conseguiu alocar. O histórico registra o tempo realmente utilizado.

**Etapa 1 em validação** · O módulo `core` é uma biblioteca Java 17. O aplicativo com janela JavaFX virá na Etapa 2. A interface Android e os adaptadores SQLite ainda não estão incluídos. Não há instalação de servidor, configuração de conta ou SDK Android para testar o núcleo.

## Executar no Windows

Na pasta do projeto, usar PowerShell e um JDK 17. Nesta máquina, a cópia portátil do Amazon Corretto fica fora do repositório. O primeiro bloco seleciona essa cópia apenas para o terminal atual. Em outro computador com JDK 17 já configurado, começar pelo segundo bloco.

```powershell
$env:JAVA_HOME = Join-Path $env:LOCALAPPDATA 'RotinaDev\jdk17.0.21_1'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

```powershell
java -version
.\gradlew.bat --version
.\gradlew.bat :core:clean :core:build
.\gradlew.bat :core:medir
```

O primeiro build pode baixar Gradle e bibliotecas de teste. Depois de preencher o cache, compilar e executar todos os testes sem download.

```powershell
.\gradlew.bat --offline :core:clean :core:build :core:medir
jdeps -s .\core\build\libs\core-0.1.0.jar
```

Em Linux ou macOS com JDK 17, usar `./gradlew :core:clean :core:build :core:medir`. Nesses sistemas o build ainda precisa de validação. O JAR de biblioteca não tem uma tela ou classe principal de aplicativo. A tarefa `medir` roda um programa de ensaio nos fontes de teste.

| Saída local após o build | Conteúdo |
|---|---|
| `core/build/libs/core-0.1.0.jar` | Biblioteca, migração e comandos SQL |
| `core/build/reports/tests/test/index.html` | Relatório JUnit 5 com detalhes de cada caso |
| `core/build/reports/checklist-teste.pdf` | Exemplo de duas páginas, gerado pelos testes |
| `core/build/reports/checklist-medicao.pdf` | Exemplo de uma página, gerado por `:core:medir` |

Os PDFs usam dados sintéticos para exercitar fonte, acentos, caixa vetorial, margens e paginação. A tarefa `clean` apaga as saídas geradas.

### Wrapper

O projeto inclui os scripts, o JAR e as propriedades do Gradle Wrapper. Para reproduzir a geração com Gradle 8.11.1 instalado, executar o comando a seguir. A soma da distribuição vem do [serviço oficial do Gradle](https://services.gradle.org/distributions/gradle-8.11.1-bin.zip.sha256).

```powershell
gradle wrapper --gradle-version 8.11.1 --distribution-type bin --gradle-distribution-sha256-sum f397b287023acdba1e9f6fc5ea72d22dd63669d59ed4a289a29b1a76eee151c6
```

## O que o núcleo entrega

| Área | Comportamento |
|---|---|
| [Domínio](core/src/main/java/br/com/rotina/core/dominio) e [tempo](core/src/main/java/br/com/rotina/core/tempo) | Categorias, configuração, cotas, recorrência e exceções. Intervalos civis com fim exclusivo. Horários reais com deslocamentos explícitos e parcelas por dia. |
| [Validação](core/src/main/java/br/com/rotina/core/validacao) | Nomes normalizados, bloqueio de exclusão com vínculos, conflitos de séries e de edição manual. |
| [Geração](core/src/main/java/br/com/rotina/core/geracao) | Fonte direta ou derivada, maiores restos, preservação, verificação de colisões, distribuição por dia, janelas e limites de duração. Avisos e saldos por categoria. |
| [Aplicação](core/src/main/java/br/com/rotina/core/aplicacao) | Comparação, divisão, duplicação, reservas de remoção e aplicação transacional de propostas com controle de revisão. |
| [Impressão](core/src/main/java/br/com/rotina/core/impressao) | Rascunho independente, medição Courier, geometria A4 e escritor PDF 1.4 WinAnsi. Texto incompatível é recusado antes da exportação. |
| [Portas](core/src/main/java/br/com/rotina/core/portas) e [SQL](core/src/main/resources/br/com/rotina/core/sql) | Contrato de sessão e transação, migração versionada, 9 consultas e 25 gravações parametrizadas. |
| [Testes e medição](core/src/test/java/br/com/rotina/core) | JUnit 5, dados de teste com semente fixa e medições reproduzíveis na JVM. |

A arquitetura, as decisões de produto e as alternativas de impressão estão no [projeto técnico](Etapa-0.md). Consulte o [inventário de dependências](Dependencias.md) e o [roteiro de validação por plataforma](Validacao.md).

### Contrato dos futuros adaptadores

1. Ativar chaves estrangeiras em todas as conexões. Usar WAL com acesso serializado. O [V001.sql](core/src/main/resources/br/com/rotina/core/sql/migracoes/V001.sql) integral serve para um banco vazio autônomo. Em uma transação do adaptador, usar `Sql.migracoes(versaoAtual, Sql.VERSAO)`, que preserva os gatilhos e exclui a moldura externa. Atualizar a versão somente quando a migração terminar com êxito.
2. Carregar todas as categorias referenciadas e as cotas candidatas do período. Para o gerador, incluir os dois dias anteriores e o dia imediatamente seguinte para verificar compromissos que atravessam a borda. Fornecer IDs persistidos positivos. Os negativos são temporários e devem receber uma nova chave ao salvar. Validar alterações de série junto com suas ocorrências existentes.
3. Executar a simulação fora da transação de escrita. O resultado apresenta blocos do período e remoções propostas. Se `aplicavel` for falso, manter a agenda original e exibir o diagnóstico. Nesse caso, os contadores de tempo disponível têm valor −1, indicando que não foram calculados.
4. Confirmar perdas previstas e verificar a revisão novamente na transação. Invalidar propostas após gravações de qualquer origem. Cada alteração de cotas, de parcelas reais ou de faixas reservadas deve ser atômica. Atualizar fixos antes de reatribuir blocos não fixos e reunir cotas coincidentes antes de regravá-las.
5. Exibir aos usuários as mensagens localizadas correspondentes aos códigos retornados. As telas fornecerão os rótulos do checklist em recursos de idioma. A prévia e a impressão direta usarão as posições do modelo de página.

## Verificação em 22/12/2026

- **45 testes aprovados** em seis classes JUnit, sem falhas, erros ou testes ignorados. A compilação usa Java 17, `-Xlint:all`, `-Werror` e `-proc:none`. O `jdeps` listou somente `java.base` para o JAR de produção.
- A execução independente em SQLite 3.54.1 repetiu 60 verificações da estrutura. Também foram preparados os 28 comandos do corpo da migração, as 9 consultas e as 25 gravações. Um ensaio de reatribuição confirmou a preservação dos minutos realizados. Esses ensaios SQL foram executados separadamente dos testes Java.
- O leitor externo `pdfinfo` reconheceu os dois exemplos como PDF 1.4 em papel A4, com uma e duas páginas. Conferir visualmente a prévia, a impressão física e o comportamento em Android nas etapas respectivas.

### Latência observada

Windows x64, Intel Core i3-10110U e 4 GB de RAM. Amazon Corretto 17.0.21.1, Gradle 8.11.1, JVM de medição limitada a 128 MB de heap. A rotina `:core:medir` faz cinco aquecimentos e 20 medições por caso, com `System.nanoTime`. O p95 é a 19ª amostra em ordem crescente. Cada simulação recebe o mês de dezembro de 2026 com três categorias. O cenário saturado distribui toda a capacidade civil. O fragmentado protege um trecho de cada hora. A latência representa o cálculo, incluindo o relatório, sem consultar SQLite nem renderizar a tela.

| Cenário | Blocos | Mediana | p95 | Máximo |
|---|---:|---:|---:|---:|
| Normal, 15 min | 137 | 46,119 ms | 75,205 ms | 76,515 ms |
| Saturado, 15 min | 179 | 32,099 ms | 35,408 ms | 37,641 ms |
| Fragmentado, 15 min | 619 | 55,754 ms | 67,042 ms | 67,575 ms |
| Normal, 5 min | 137 | 50,312 ms | 58,582 ms | 68,285 ms |
| Saturado, 5 min | 179 | 44,322 ms | 45,407 ms | 46,656 ms |
| Fragmentado, 5 min | 558 | 125,220 ms | 152,880 ms | 171,481 ms |
| PDF A4 de 20 itens, 4.863 bytes | 20 | 4,919 ms | 8,996 ms | 14,218 ms |

A medição de PDF inclui layout, serialização, escrita e fechamento do arquivo local. Essas amostras atenderam às metas de 300 ms e 500 ms no ambiente descrito. Ainda faltam medições dos aplicativos empacotados em cada plataforma. O limite de heap usado no ensaio não mede a RAM total do processo.

### Limites e decisões

- O gerador é guloso e determinístico. Uma sobra indica o que o algoritmo não conseguiu encaixar. Não há garantia de solução ótima. Se houver espaço, ele evita deixar um saldo menor que a duração mínima. Cotas de 75 minutos com limites de 30 e 60 podem usar blocos de 45 e 30.
- O exemplo da Etapa 0 foi corrigido após um teste. Ao dividir 105 e 165 minutos semanais por sete com passo 10, os pisos já usam os três passos disponíveis, resultando em 10 e 20 minutos.
- A compatibilidade efetiva das APIs do Android 26, o SQLite dos aparelhos, o tema e a impressão física ainda aguardam as etapas de plataforma. O PDF usa fonte base-14 e pode variar ligeiramente entre leitores. O backup operacional fica para a Etapa 4.

## Publicação privada

O GitHub é usado somente durante o desenvolvimento. A pasta local já foi inicializada com o commit da Etapa 0. O plugin conectado não oferece criação de repositórios e a CLI local precisa de autenticação. Caso o repositório privado `rotina` ainda não exista na conta correta, estes comandos publicam somente os commits locais. O primeiro é interativo. Nunca colar tokens, senhas ou chaves em arquivos do projeto.

```powershell
gh auth login --hostname github.com --git-protocol https --web
gh auth setup-git
gh auth status
git log -1 --oneline
gh repo create rotina --private --source=. --remote=origin --push
gh repo view --json name,visibility
```

Com o remoto privado já configurado, revisar os arquivos da Etapa 1 e fazer o commit e o envio apenas após sua aprovação.

```powershell
git status --short
git diff --cached --check
git diff --cached --stat
git commit -m "Implementa o núcleo offline, o gerador, o PDF e os testes da Etapa 1"
git push -u origin main
```
