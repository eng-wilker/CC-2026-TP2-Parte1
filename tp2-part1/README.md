# TP2 - Parte 1: Azure Functions em Kubernetes

Base: `part4/cc-proj-fun`, commit `b193bf1` do repositorio do grupo.
As partes anteriores permanecem intactas. Esta pasta contem a versao TP2.

**Estado:** codigo e testes locais preparados; deploy Docker/ACA/AKS, mediacoes e
precos regionais exigem a execucao pelo colega com acesso ao Azure.
O [relatorio](report.html) e um modelo de tres paginas com campos PENDENTE:
nao entregar como se contivesse resultados experimentais.

## 1. O que mudou e por que

- `REDIS_PORT=10000`, `REDIS_TLS=true` por omissao. No AKS: `6379`, `false`.
  Valores invalidos falham explicitamente; falhas da cache continuam a ser
  registadas e a usar o caminho da base original para Cosmos.
- `/data/media` e uma constante. Se nao existir no arranque, usa Blob.
  Se existir, usa ficheiros; nunca cria o diretorio. Erros de acesso ou um
  caminho que nao seja diretorio nao provocam fallback silencioso para Blob.
- O ID mantem o SHA-1 hexadecimal maiusculo da parte 4. Apenas esse formato
  e permitido; nomes de caminhos, ficheiros internos e traversal sao recusados.
- Cada ficheiro guarda o content type e os bytes juntos. Primeiro escreve-se
  um temporario na mesma pasta e depois faz-se um rename atomico. Um lock de
  ficheiro partilhado protege a verificacao de existencia/publicacao entre JVMs.
  O lock so abrange a publicacao, nao a escrita do conteudo.
  Nao ha fallback para um move nao atomico.
- O PDF exige **409 para ID existente**, enquanto a parte 4 devolvia 200.
  A nova versao devolve 409 em ambos os backends; inclui o ID no corpo textual,
  pois os workloads do professor reutilizam imagens e capturam esse ID.
  O baseline antigo nao e alterado. Separar estes 409 esperados dos erros
  inesperados na comparacao. GET inexistente: 404; ID invalido: 400.
- Mesmos endpoints `/rest/...`; nenhuma migracao para Tomcat. Ha um timer
  nesta base: `auction-cache-refresh`, a cada minuto.
- As duas replicas partilham `AzureWebJobsStorage` e host ID `cc-tp2-aks`.
  ACA usa `cc-tp2-aca`, local usa `cc-tp2-local`: nunca usar o host ID da
  Function App original. O host Functions coordena os timers com leases Blob.
  Isto demonstra uma execucao por periodo em funcionamento normal, nao uma
  garantia universal de exactly-once perante todas as falhas.

## 2. Pre-requisitos e seguranca

No computador do colega: Git, Docker com containers Linux, Azure CLI,
kubectl, PowerShell 7 (ou Windows PowerShell 5.1), Node.js LTS compativel com
Faker 10 e Artillery. JDK 21/Maven sao opcionais se construir via Docker.

Executar os exemplos a partir desta pasta. Substituir todos os `<...>`.
No Windows, se scripts locais estiverem bloqueados e nao houver politica
organizacional a impedir, usar `Set-ExecutionPolicy -Scope Process RemoteSigned`
apenas na consola atual. Testes dos scripts: `.\tests\scripts.Tests.ps1`.
Confirmar a subscricao com `az account show`, e nao executar comandos que
criem recursos pagos sem verificar quota, regiao e credito disponivel.
Nao executar Terraform nesta pasta: o Projeto 1 ja fornece Cosmos, Search
e a conta de armazenamento. Nunca apagar o resource group do Projeto 1.

Os ficheiros `*.env`, resultados, dados gerados e configuracoes temporarias
com secrets estao ignorados. O Dockerfile usa uma allowlist: apenas POM,
host, fontes e testes entram no build. Nao publicar app.env, cluster.env,
local.settings.json, logs com credenciais ou state Terraform.
Kubernetes Secret e base64, nao uma protecao contra utilizadores com RBAC
para ler secrets. O colega exporta as chaves na propria maquina.

## 3. Construir, testar localmente e publicar

```powershell
# Opcional, sem Docker: compila e executa todos os testes.
mvn -B -f .\functions\pom.xml clean package -DfunctionAppName=cc-tp2

docker buildx build --platform linux/amd64 --load -t <dockerhub-user>/cc-tp2:<tag> .\functions
.\scripts\export-settings.ps1 -ResourceGroup <rg-projeto1> -FunctionApp <function-app>
# Nao montar /data/media neste ensaio: usa Blob e Redis geridos.
docker run --rm --name cc-tp2-local -p 8080:80 --env-file .\app.env <dockerhub-user>/cc-tp2:<tag>
```

Noutra consola, verificar `curl.exe -f http://localhost:8080/rest/ctrl/version`
e executar os dois workloads (secao 7) com `-t http://localhost:8080/rest`.
Conservar saida/JSON; parar este container antes de medir o baseline, para
o timer local nao alterar a cache gerida durante a comparacao.

```powershell
docker login
docker push <dockerhub-user>/cc-tp2:<tag>
# Guardar o digest apresentado; preferir user/image@sha256:... no deploy.
```

Docker Hub publico evita ACR para este trabalho; confirmar que a imagem nao
contem segredos. Para repositorio privado configurar imagePullSecret no AKS
e autenticacao do registry na ACA; os manifests fornecidos assumem imagem publica.
Nao aplicar segredos ficticios nem substituir falhas por valores de exemplo.

## 4. Azure Container Apps (etapa obrigatoria antes de AKS)

Usar resource group separado, na regiao verificada do Projeto 1.
Os comandos seguintes criam recursos com custo:

```powershell
az group create -n <rg-tp2-aca> -l <regiao>
az containerapp env create -g <rg-tp2-aca> -n <ambiente-aca> -l <regiao>
.\scripts\deploy-containerapp.ps1 -ResourceGroup <rg-tp2-aca> -Environment <ambiente-aca> `
  -Name <nome-aca> -Image <dockerhub-user>/cc-tp2:<tag> -AcceptAzureCharges
```

Testar `https://<fqdn>/rest/ctrl/version`, os uploads/downloads e os dois
workloads contra esse target. O script injeta configuracao como secrets,
mantem uma replica ativa para os timers e nao monta `/data/media`.
Guardar evidencia antes de apagar: `az containerapp delete -g <rg-tp2-aca>
-n <nome-aca> --yes`. Apagar tambem ambiente/recursos exclusivos que ja nao
sejam necessarios, verificando antes o que pertence ao grupo.
Nao deixar a ACA ativa durante a comparacao final: partilharia Redis gerido.

## 5. Criar AKS e instalar

Descobrir a **regiao real do Cosmos**; a regiao escrita no POM e apenas uma
configuracao do projeto e nao prova onde o colega fez deploy.

```powershell
az cosmosdb show -g <rg-projeto1> -n <cosmos-account> --query locations[].locationName -o tsv
az group create -n <rg-tp2-aks> -l <mesma-regiao-cosmos>
az aks create -g <rg-tp2-aks> -n <cluster> -l <mesma-regiao-cosmos> `
  --node-count 2 --node-vm-size Standard_B2als_v2 --node-osdisk-size 32 `
  --node-osdisk-type Managed --tier free --generate-ssh-keys
az aks get-credentials -g <rg-tp2-aks> -n <cluster>
kubectl config current-context
.\scripts\deploy.ps1 -Image <dockerhub-user>/cc-tp2:<tag> -ExpectedContext <contexto-confirmado>
kubectl -n cc-tp2 get service application --watch
```

Se a subscricao nao permitir o SKU pedido, nao trocar silenciosamente:
guardar o erro e confirmar com o professor. Apenas o Service `application`
e LoadBalancer; Redis e ClusterIP. IP de saida/recursos do AKS nao sao outro
Service publico da aplicacao.

Objetos: Namespace, Secret gerado diretamente de `app.env` e `cluster.env`,
StorageClass, PVC RWX, dois Deployments, dois Services.
O Secret nao e versionado com valores: `deploy.ps1` gera o objeto com
`kubectl create secret --from-env-file --dry-run=client -o json` e aplica-o.

Functions: duas replicas em nos distintos; request 250m CPU/768Mi cada,
limit 1 CPU/1536Mi. Redis: request 100m/128Mi, limit 500m/256Mi,
maxmemory 128mb/allkeys-lru; deixa margem para overhead fora da cache.
Sao valores iniciais, nao resultados de tuning: verificar `kubectl top pods`,
`kubectl describe nodes` e OOMKilled antes de avaliar. Probes de startup e
readiness usam `/rest/ctrl/version`; esta readiness valida o host/worker HTTP,
nao garante disponibilidade de Cosmos/Search. Rollout troca uma replica de
cada vez, sem exigir um terceiro no.

**Locks SMB:** StorageClass propria sem `nobrl`, com `cache=none` e
`actimeo=0`, para coordenar rename/existencia entre nos. Nao acrescentar
`nobrl` dos exemplos de tuning genericos: desativa os locks remotos.
Uma falha de lock/rename devolve 500 e aparece nos logs.
As provas da secao 6 sao obrigatorias no volume Azure Files real; testes no
Windows nao provam o comportamento do SMB/CSI.
O PVC e destruivel: nao guardar ali a unica copia dos dados.

## 6. Provas funcionais a guardar

```powershell
New-Item -ItemType Directory -Force .\results
kubectl -n cc-tp2 get pods -l app=application -o wide
# Confirmar que os dois pods estao em nos diferentes.
# Em duas consolas, substituir nomes dos pods:
kubectl -n cc-tp2 port-forward pod/<pod-A> 18081:80
kubectl -n cc-tp2 port-forward pod/<pod-B> 18082:80
# Numa terceira:
.\scripts\verify-media.ps1 -ReplicaA http://localhost:18081/rest -ReplicaB http://localhost:18082/rest
```

Prova A->B e B->A com bytes iguais, oito uploads concorrentes com exatamente
um 200 e sete 409, e respostas 400/404. O teste usa ficheiros novos.
Port-forward serve so para esta prova: medir desempenho pelo IP publico.
Fechar as consolas de port-forward no fim.

Depois de estabilizar ambos os pods, observar pelo menos tres periodos completos:

```powershell
kubectl -n cc-tp2 logs -l app=application --all-containers=true --prefix --timestamps `
  --since=5m --tail=-1 --max-log-requests=10 > .\results\timers.log
```

Pesquisar `TIMER_START` e `TIMER_COMPLETE`: um invocation ID por periodo de
um minuto para `auction-cache-refresh`, nao um por pod. Conferir os dados
de agendamento em `timer=`; nao contar START e COMPLETE como duas execucoes.
Guardar nomes dos dois pods, timestamps, host ID (nao as chaves) e o
intervalo observado. Se houver execucoes duplicadas, nao dar esta prova por
concluida: verificar host IDs e AzureWebJobsStorage.

Reinicio Redis durante workload (consola separada):

```powershell
kubectl -n cc-tp2 exec deployment/redis -- redis-cli SET tp2:restart-proof present
kubectl -n cc-tp2 exec deployment/redis -- redis-cli GET tp2:restart-proof
# Iniciar workload; registar UTC e UID do pod antes/depois:
[DateTime]::UtcNow.ToString('o')
kubectl -n cc-tp2 get pods -l app=redis -o wide
kubectl -n cc-tp2 delete pod -l app=redis
kubectl -n cc-tp2 rollout status deployment/redis --timeout=120s
kubectl -n cc-tp2 exec deployment/redis -- redis-cli GET tp2:restart-proof
```

O comando redis-cli recebe a password via REDISCLI_AUTH, nao pela linha de
comando. A chave deve desaparecer: nao ha AOF, RDB ou PVC para Redis.
Guardar latencias/erros por intervalo, logs e recuperacao da cache.
O fallback para Cosmos pode aumentar carga/latencia e os timers aquecem
novamente as listas. Nao afirmar "sem erros" sem medir.

## 7. Dados e avaliacao comparavel

Estao incluidos os workloads necessarios dos ZIPs lab3/lab5 e as suas
dependencias, sem alterar o conteudo dos scripts fornecidos. Foram omitidos
os workloads Tomcat e os ensaios fora do ambito do TP2.
Nao usar os targets do professor neles escritos.

```powershell
Push-Location .\workloads\cc-proj-test-lab5
npm install
npm install --global artillery
node --version
artillery --version
# SO se faltarem os dados do Projeto 1; criar apenas UMA vez na base partilhada:
artillery run -t https://<function-app>.azurewebsites.net/rest create-users-fun.yml
artillery run -t https://<function-app>.azurewebsites.net/rest create-auctions-fun.yml
artillery run -t https://<function-app>.azurewebsites.net/rest create-bids-fun.yml
Pop-Location
```

Se os dados ja existirem, obter do colega os `users.data`/`auctions.data`
correspondentes (contem passwords de teste; nao publicar).
Nao executar limpeza na base partilhada sem autorizacao e backup.
Esperar indexacao do Azure AI Search e verificar que `SEARCH_URL/KEY/INDEX`
sao os mesmos nos dois deployments.

**Importante:** o PVC novo nao contem os blobs do Projeto 1. Popular as
imagens do conjunto do professor antes de medir:

```powershell
.\scripts\seed-media.ps1 -Target http://<ip-publico>/rest
.\scripts\seed-media.ps1 -Target https://<function-app>.azurewebsites.net/rest
```

As imagens sao enderecadas pelo mesmo hash. Isto cobre os ficheiros usados
pelos workloads incluidos. Se os dados existentes referirem outras imagens,
copiar tambem esses bytes via POST e verificar cada ID/GET; nao tolerar
404 por falta de migracao de media como se fosse uma diferenca de desempenho.

```powershell
.\scripts\run-workloads.ps1 -Baseline https://<function-app>.azurewebsites.net/rest `
  -Cluster http://<ip-publico>/rest -Repetitions 3
.\scripts\summarize-results.ps1 -InputDirectory .\results
.\scripts\measure-quiet.ps1 `
  -BaselineUrl https://<function-app>.azurewebsites.net/rest/auction/any/popular?st=0 `
  -ClusterUrl http://<ip-publico>/rest/auction/any/popular?st=0 -QuietSeconds 900
.\scripts\collect-cpu-credits.ps1 -ResourceGroup <rg-tp2-aks> -Cluster <cluster> `
  -StartUtc <inicio-ISO-UTC> -EndUtc <fim-ISO-UTC>
```

Clientes na mesma maquina/rede para ambos. O runner alterna baseline/cluster
entre repeticoes, conserva os workloads e guarda horarios/versao do cliente.
Para local e ACA executar os mesmos ficheiros manualmente com `artillery run
-t <target>/rest -o <resultado.json> <workload>.yml`; em lab3, definir
`$env:NODE_PATH` para o caminho absoluto de `lab5\node_modules` e copiar
`users.data` de lab5 para lab3.

Comparar por endpoint median/p95/p99 e contagens de status/timeouts; incluir
POST/GET media. `counters.csv` conserva todos os contadores; separar 409
esperados dos uploads repetidos, conflitos de bids, 429 de Cosmos e 5xx.
Nao calcular percentis globais fazendo a media dos percentis de cada run.
Warm-up faz parte do JSON agregado original: para steady-state usar os
intervalos da fase Test e explicar o filtro, ou declarar que os numeros
incluem warm-up. Nao misturar metodos.

O workload misto modifica a base: comparar snapshots equivalentes ou
alternar a ordem e quantificar crescimento/fechos de auctions. Nao executar
os dois clientes simultaneamente sobre a mesma base para a comparacao normal.
Garantir auctions abertas durante os ensaios e esperar convergencia do indice.

O ensaio quiet mede a primeira chamada e a repeticao imediata, incluindo
DNS/TCP/TLS no primeiro pedido. Nao prova cold start sozinho: o timer por
minuto pode manter Functions quentes; no AKS as replicas e probes ficam
ativas. Nao desativar timers apenas para fabricar um cold start.

Para isolar componentes, executar adicionalmente no AKS: (A) Blob + Redis
gerido (retirar mount/volume e overrides Redis num manifesto de experiencia);
(B) PVC + Redis gerido; (C) Blob + Redis interno; (D) PVC + Redis interno.
Usar a mesma imagem, clientes e carga. Evitar que timers de outras versoes
concorram sobre a cache gerida; documentar esta interferencia se mantida.
As comparacoes principais continuam a ser sempre contra Projeto 1.
Guardar os manifests exatos de cada experiencia e repor o deployment final.

## 8. Custos e relatorio

Preencher `prices.example.json` numa copia `results\prices.json` com precos
da regiao/tier reais e data/fontes. Campos nulos sao recusados pelo calculador.
Consultar Azure Pricing Calculator/Retail Prices API e o custo efetivo:

- https://azure.microsoft.com/pricing/calculator/
- https://learn.microsoft.com/rest/api/cost-management/retail-prices/azure-retail-prices
- https://azure.microsoft.com/pricing/details/kubernetes-service/
- https://azure.microsoft.com/pricing/details/functions/
- https://azure.microsoft.com/pricing/details/managed-redis/

`vm_hour` e por no; `disk_month` por disco; os restantes sao totais do
sistema. Incluir disco de 32 GiB no SKU faturado, IP de saida + IP de entrada,
LB, Azure Files/capacidade/transacoes, registry e logs se usados.
`stopped_month` e o total dos recursos retidos com AKS stopped/deallocated:
compute deixa de ser cobrado, mas discos/storage/IP e outros recursos
retidos podem continuar a ser. Cluster simplesmente sem pedidos NAO esta
stopped. Estimar 730 h/mes e indicar essa convencao.

```powershell
.\scripts\costs.ps1 -Prices .\results\prices.json -RequestsPerSecond 5 > .\results\costs.json
```

O modelo compara custo fixo mensal do cluster e Redis gerido + Functions,
com grants mensais e GB-s/pedido medidos. Usar grants apenas se disponiveis
na subscricao e no plano real. Nao usar duracao de rede como GB-s faturado.
Cosmos/Search/storage dos timers mantidos em ambos nao sao poupanca.
Medir custos variaveis de storage/rede em separado: o modelo de intersecao
supoe-os constantes/equivalentes no intervalo, nao promete custo total
exatamente constante. Validar se o throughput do ponto de equilibrio cabe
nos nos B-series antes de chamar ao cluster "mais barato".

Preencher `report.html` com resultados reais, autores e SHA final, imprimir
em PDF A4 sem cabecalhos/rodapes e verificar **no maximo 3 paginas**.
O numero ~0.14 USD/h do enunciado e ilustrativo, nao uma cotacao regional.

## 9. Finalizar entrega e libertar recursos

- Rever o diff de `tp2-part1` e confirmar que nenhuma chave/dado sensivel
  esta staged. Identificar no relatorio o commit que contem codigo e manifests.
- Nao reescrever a historia das partes anteriores. Fazer commit e push da
  nova pasta para o repositorio do grupo; confirmar que o colega consegue clonar.
- Anexar o PDF final e o commit/URL no canal indicado pelo docente.
  O enunciado fornecido nao identifica Moodle/Fenix/outra plataforma.
- Sem os resultados do colega, deploy e relatorio final ficam pendentes.
- Prazo tardio no enunciado: 7 dezembro 2026, penalizacao 10%.

Depois de guardar toda a evidencia e confirmar os nomes:

```powershell
# Paragem temporaria (custos retidos; confirmar estado no Azure):
az aks stop -g <rg-tp2-aks> -n <cluster>
# Para retomar: az aks start -g <rg-tp2-aks> -n <cluster>
# No fim, DESTRUIR o cluster dedicado; perde-se o media do volume:
az aks delete -g <rg-tp2-aks> -n <cluster> --yes
```

Confirmar que o node resource group, discos, shares, IPs e recursos ACA
exclusivos foram removidos; apagar apenas os recursos dedicados que restarem.
Nunca usar o resource group do Terraform/Projeto 1 nestes comandos.
