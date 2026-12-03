# CC-2026 - TP2 Parte 1

Entrega de teste do Projeto 2, Parte 1: Azure Functions em container,
Redis no Kubernetes e media em volume partilhado, com duas replicas.

## Comecar

```powershell
git clone https://github.com/eng-wilker/CC-2026-TP2-Parte1.git
cd CC-2026-TP2-Parte1
cd tp2-part1
```

- [Instrucoes de build, deploy e testes](tp2-part1/README.md)
- [Validacoes locais e verificacoes ainda pendentes](tp2-part1/VALIDATION.md)
- [Modelo de relatorio PDF - nao e o relatorio final](tp2-part1/report-template.pdf)
- [Relatorio editavel](tp2-part1/report.html)

**Estado:** 36 testes Java aprovados e manifests validados localmente.
Docker/ACA/AKS, media entre nos, timers e medicoes de desempenho/custos
ainda precisam de ser executados pelo colega com acesso ao Azure.
Nao ha resultados Azure inventados nem garantia de validacao remota.

Nao publicar chaves, `app.env`, `cluster.env`, ficheiros de dados de teste
ou resultados que contenham informacao sensivel. Os recursos Azure podem
gerar custos; seguir as instrucoes antes de criar ou apagar recursos.

Base preservada em [eng-wilker/CC-2026](https://github.com/eng-wilker/CC-2026),
parte 4, commit `b193bf1`. Este repositorio contem apenas a entrega TP2;
o repositorio original nao foi alterado.
