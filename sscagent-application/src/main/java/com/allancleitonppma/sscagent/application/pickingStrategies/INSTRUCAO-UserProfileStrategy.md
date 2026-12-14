# Perfil de Coleta — como funciona

## O que é um perfil de coleta

Um perfil de coleta é a **forma exclusiva de coletar um determinado produto**.

Normalmente, todos os produtos seguem as mesmas regras globais do sistema: fração de validade do varejo e do atacado, movimentação máxima, troca de rua, quantidade que é considerada atacado etc. Com um perfil, um produto específico passa a ter **regras próprias**, que valem só para ele, sem mudar a regra dos outros produtos.

Isso serve, por exemplo, para:

- coletar um produto mais velho do que a regra global permitiria;
- considerar atacado a partir de uma quantidade menor (ou maior) para aquele produto;
- acabar primeiro com um produto que está velho no estoque;
- coletar frango em quantidade de atacado respeitando o tamanho pedido (pacotes por caixa), com as regras de atacado — coisa que a coleta por condição genérica não faz.

Os perfis são criados e editados na interface gráfica e ficam salvos em arquivo JSON. Cada perfil tem:

- **Id** — o identificador do perfil (obrigatório).
- **Descrição** — um comentário livre para você anotar **por que** criou aquele perfil. Use sem medo: é para você mesmo lembrar depois.

## Campos do perfil

- **Produto** — o código do produto ao qual o perfil se aplica.
- **Fração de validade do varejo** — a validade mínima que um palete/caixa precisa ter para ser coletado em quantidade de varejo, como fração dos dias de produção do produto. Exemplo: produto com 90 dias de produção e fração 1/6 → só coleta o que tiver **15 dias ou mais** para vencer. A regra global é 1/3; no perfil você pode deixar mais frouxa (pegar produto mais velho) ou mais apertada.
- **Fração de validade do atacado** — a mesma coisa, para quantidade de atacado. A regra global é 2/3. Exemplo: 90 dias de produção com fração 3/6 → mínimo de **45 dias** para vencer.
- **Movimentação máxima** — quantos paletes, no máximo, podem estar na frente do palete que se quer pegar no atacado. Se precisar movimentar esse número ou mais, aquele palete é descartado e tenta-se o próximo mais velho. Na regra global é 7 (movimentar menos de 7).
- **Troca de rua por diferença de validade (%)** — no atacado, o sistema fica na mesma rua o máximo que der. Só troca de rua se o palete da outra rua for pelo menos essa porcentagem **mais velho** que o palete mais velho da rua atual. Na regra global é 16%.
- **Regra de atacado própria** — a partir de que quantidade o pedido é considerado atacado **para este produto**: um percentual do estoque do produto **ou** um número de caixas (o que atingir primeiro). Exemplo: 10% ou 5 caixas. Na regra global é 10% ou 100 caixas.
- **Modo de busca** — por palete ou por caixas individuais (ver abaixo).
- **Modo de ativação** — quando o perfil entra em cena: "gatilho casa" ou "sempre" (ver abaixo).
- **Gatilhos** — as condições que ativam o perfil no modo "gatilho casa" (ver abaixo).

## Modo de busca: por palete OU por caixas individuais

Exatamente **um** dos dois modos deve estar marcado. Se os dois estiverem marcados, ou nenhum, o perfil é **recusado** na criação.

### Busca por palete

A coleta é feita palete a palete, e **a condição do pedido conta**: se o pedido pede `PAC = 8`, só são pegos paletes cujas caixas têm 8 pacotes — nunca outro tamanho.

- Em quantidade de **atacado**, valem as regras de atacado com os números do perfil: fica na mesma rua o máximo possível (rua base), só troca de rua por palete suficientemente mais velho (troca de rua %), respeita a movimentação máxima, e o palete que sobra com caixas é o **mais novo** dos pegos.
- Em quantidade de **varejo** (só acontece em perfil no modo "sempre"), pega pelo palete de **acesso mais fácil** primeiro, começando pelo último palete visitado daquele produto, se ele ainda tiver caixas.

### Busca por caixas individuais

A coleta é feita caixa a caixa, e **a condição do pedido é ignorada**: quem manda são as frações de validade do perfil.

O sistema pega a **caixa mais velha primeiro**, respeitando a fração de validade do perfil (a de varejo ou a de atacado, conforme a quantidade). É o modo para acabar com um produto que está velho no estoque, seguindo regras diferentes das globais.

> Parece contraditório um modo levar a condição em conta e o outro ignorar, mas é assim mesmo: é o que permite pegar o frango como atacado quando ele vem com condição de tamanho, e ao mesmo tempo ter um perfil que simplesmente limpa o estoque velho de outro produto caixa a caixa.

## Modo de ativação: "gatilho casa" ou "sempre"

### Gatilho casa

O perfil só entra em cena quando **as duas coisas** acontecem juntas:

1. a condição do pedido casa com um dos gatilhos do perfil; **e**
2. a quantidade do pedido é de **atacado** pela regra de atacado do perfil.

Se o gatilho casar mas a quantidade for de **varejo**, o perfil **não** assume: o pedido segue para a coleta por condição genérica, como aconteceria sem perfil.

O casamento do gatilho é por **igualdade exata** da condição: gatilho `PAC = 8` casa com pedido `PAC = 8`, e só. Gatilho `DIAS >= 15` casa com pedido `DIAS >= 15`, mas não com `DIAS = 20`. Quem define as condições é você, na interface, ao analisar a observação do pedido — então dá até para criar uma condição que só o perfil interpreta.

### Sempre

O perfil assume **todos** os pedidos daquele produto, em quantidade de varejo e de atacado, sempre pelas frações de validade e regras dele. Os gatilhos não são necessários nesse modo.

## Exemplos

### Frango 11046 — por palete, modo gatilho

- Frações: varejo 1/3, atacado 2/3 (as globais).
- Movimentação máxima 7, troca de rua 16%.
- Atacado: 10% do estoque ou 100 caixas.
- Busca por palete.
- Gatilhos: `PAC = 7`, `PAC = 8`, `PAC = 9`, `PAC = 10`, `PAC = 11`.

Um pedido grande de frango com `PAC = 8` casa com o gatilho e é atacado → cai no perfil: só paletes C/8, com as regras de atacado. Um pedido pequeno de frango com `PAC = 8` casa com o gatilho, mas é varejo → segue para a coleta por condição genérica.

### Produto tipo 5020 — caixas individuais

- Frações: varejo 1/6, atacado 3/6 (mais frouxas que as globais, para pegar produto mais velho).
- Atacado: 10% do estoque ou 5 caixas.
- Busca por caixas individuais.
- Gatilho de exemplo: `DIAS >= 15`.

Em quantidade de atacado com a condição casando, o perfil coleta caixa a caixa, da mais velha para a mais nova, respeitando a fração de atacado dele (3/6) e ignorando a condição na hora de escolher as caixas.

## Resumo da decisão

| Situação | Quem coleta |
|---|---|
| Produto sem perfil | Fluxo normal, regras globais |
| Perfil no modo **sempre** | O perfil, varejo e atacado |
| Perfil no modo **gatilho**, condição casa **e** quantidade de atacado | O perfil |
| Perfil no modo **gatilho**, quantidade de varejo (mesmo casando o gatilho) | Fluxo normal (condição genérica) |
| Perfil no modo **gatilho**, condição não casa | Fluxo normal (condição genérica / atacado / varejo global) |
