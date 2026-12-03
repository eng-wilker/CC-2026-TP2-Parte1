# Verificacao da entrega

## Confirmado localmente em 3 dezembro 2026

| Verificacao | Resultado |
|---|---|
| Maven / JDK 21, `package -DfunctionAppName=cc-tp2` | BUILD SUCCESS |
| Suite Java | 36 testes, 0 falhas, 0 erros, 0 skipped |
| Binding gerado das Functions | 24 Functions, incluindo o timer por minuto |
| Concorrencia de media | Testes de threads e 4 JVMs independentes; 1 vencedor, restantes 409 |
| Leitura durante upload | 404 ou ficheiro completo; sem leitura parcial |
| Media | Bytes/content type, 400/404/409, diretorio nao criado, Blob fallback |
| Redis | Defaults Azure, overrides cluster, rejeicao de configuracao invalida |
| HTTP upload repetido | Teste do handler: 409 com ID no corpo |
| Kubernetes | Kubeconform strict: 7 objetos validos, 0 invalidos, 0 ignorados |
| PowerShell | Parsing e testes de env, custos/ponto de equilibrio e extracao de resultados aprovados |
| Scripts HTTP de media | Executados contra um harness HTTP local usando FileMediaStore; verificacoes entre dois listeners e seed das 41 imagens aprovados |
| PDF modelo | 3 paginas |
| Projeto 1 | Ficheiros versionados da base permanecem inalterados |

O harness HTTP NAO e o host Azure Functions: testa os scripts e o backend
de ficheiros, nao substitui a execucao Docker/AKS. Os testes de concorrencia
foram em disco Windows; nao comprovam os locks remotos do Azure Files.
Os casos de falha intencional de I/O escrevem logs SEVERE esperados nos testes.

## Pendente - executar pelo colega antes de entregar

1. Construir/arrancar a imagem Linux com Docker e executar os dois workloads.
2. Publicar a imagem no registry e executar/testar em Azure Container Apps.
3. Criar AKS com o SKU, numero de nos, disco e regiao pedidos.
4. Aplicar os manifests e confirmar readiness das duas replicas em nos distintos.
5. Executar `verify-media.ps1` contra cada pod: prova real sobre o PVC SMB.
6. Observar o timer por pelo menos tres periodos completos, cruzando os logs dos dois pods.
7. Carregar o mesmo media no PVC e executar os dois workloads contra baseline/AKS.
8. Recolher p50/p95/p99 por endpoint, erros, pedidos apos silencio e CPU credits.
9. Reiniciar Redis durante carga e guardar perda da cache e recuperacao.
10. Obter precos regionais/tier reais e calcular custos e ponto de equilibrio.
11. Completar o relatorio com resultados, autores e commit real; verificar limite de 3 paginas.
12. Confirmar a plataforma de submissao com o docente e eliminar recursos pagos exclusivos.

**Nao foram feitos deploys Azure nem alterados recursos pagos. Esta entrega
e para o colega testar; nao e uma declaracao de conclusao dos ensaios
remotos.** O README contem os comandos e os criterios de verificacao.
