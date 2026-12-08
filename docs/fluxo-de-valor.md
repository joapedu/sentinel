# Mapeamento do fluxo de valor — Sprint 2

## O fluxo real, da ideia ao "no ar"

```mermaid
flowchart LR
    A["Cartão no quadro<br/>(Backlog → Em andamento)"] --> B["Desenvolvimento<br/>na branch"]
    B --> C["PR aberto"]
    C --> D["Espera por revisão"]
    D --> E["Revisão / ajustes"]
    E --> F["Espera pelo merge"]
    F --> G["CI na main"]
    G --> H["Implantação<br/>(até a Sprint 2: merge com CI verde;<br/>depois: workflow Deploy → Render)"]

    classDef espera fill:#fde2e1,stroke:#c0392b;
    class D,F espera;
```

As etapas em vermelho são de **espera** e não aparecem no quadro: o cartão fica em "Em revisão" ou "Concluído" sem mostrar quanto tempo o trabalho ficou parado.

## Medição de três itens concluídos

Os horários são **corridos** (UTC−3) e vêm do git: datas dos commits e do merge na `main`.

```bash
# por PR integrado: primeiro e último commit da branch e data do merge
for m in 8ffdf05 9c37bfe e9defa9; do
  echo "$m $(git log -1 --format=%s $m)"
  git log --format='  commit %aI %h' "$m^1..$m^2" | sort | sed -n '1p;$p'
  git log -1 --format='  merge  %aI' "$m"
done
```

- **Processamento** é o tempo entre o primeiro e o último commit da branch (desenvolvimento observável no git).
- **Espera** é o tempo entre o último commit e o merge (revisão e espera pelo merge).

| Item | Primeiro commit | Último commit | Merge | Processamento | Espera | Lead time | Eficiência de fluxo |
|---|---|---|---|---|---|---|---|
| PR #39 `feat/auth` | 28/09 10:55 | 28/09 11:43 | 29/09 22:14 | **0,8 h** | **34,5 h** | 35,3 h | **2,3 %** |
| PR #41 `feat/sprint-1` | 02/10 20:13 | 02/10 20:13 | 02/10 20:38 | *ver nota* | **0,4 h** | 0,4 h | *ver nota* |
| PR #55 `feat/sprint-2` | 01/12 01:14 | 01/12 01:14 | 04/12 01:57 | *ver nota* | **72,7 h** | 72,7 h | *ver nota* |

As datas de abertura e de revisão dos PRs separam "espera por revisão" de "espera pelo merge":

```bash
gh pr view 55 --json createdAt,mergedAt,reviews --jq '{aberto: .createdAt, merge: .mergedAt, revisoes: [.reviews[].submittedAt]}'
```

**Eficiência de fluxo média medida:** 2,3 % (só o #39 tem processamento observável no git).

## Gargalo

**A espera entre o fim do desenvolvimento e o merge.** A espera média foi de **35,9 h** por PR (34,5 h, 0,4 h e 72,7 h), contra menos de 1 h de processamento observável. No #39, 97,7 % do lead time foi espera; no #55, praticamente 100 %.

Há uma causa associada ao gargalo: **o tamanho do lote.** Os PRs #41 e #55 chegaram com 2.631 e 2.181 linhas num único commit (`git diff --shortstat <merge>^1 <merge>`). PRs grandes demoram mais para ser revisados e acumulam a integração no fim da sprint.

## Melhoria proposta

| | |
|---|---|
| **Mudança no processo** | PRs pequenos (meta de até 400 linhas alteradas) abertos assim que houver uma fatia funcional, cada um com um revisor designado na abertura, e acordo de revisão em até 24 h corridas |
| **Responsável** | *a definir pela equipe* (sugestão: quem estiver como "revisor da semana", em rodízio) |
| **Prazo** | Desde as duas primeiras semanas do próximo projeto |
| **Métrica-alvo** | **Mediana da espera (último commit → merge) abaixo de 24 h** e **eficiência de fluxo média acima de 15 %**, medidas com os mesmos comandos deste documento, com a distribuição por PR |
