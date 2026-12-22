# Horas Extras

Programa desktop para apontamento **pessoal** de horas extras. Cada pessoa instala no próprio computador e os dados ficam só ali, sem servidor, login ou internet.

## Instalação

Use um dos arquivos de `release\2.0.1\`. Nenhum dos dois exige Java instalado:

- **`HorasExtras-2.0.1-Instalador.exe`** (recomendado). Permite escolher a pasta e cria os atalhos no menu Iniciar e, se quiser, na área de trabalho. Não pede senha de administrador. Para atualizar, feche o programa e rode o instalador novo por cima. As etapas ficam registradas em `%ProgramData%\HorasExtras\logs\instalador\`.
- **`HorasExtras-2.0.1-portatil.zip`**. É só descompactar em qualquer pasta e abrir o `HorasExtras.exe`.

O programa abre numa janela própria, usando o Microsoft Edge que já vem no Windows. Fechar a janela encerra o programa. Se o Edge não estiver disponível, ele abre no navegador padrão junto com uma pequena janela de controle.

## O que dá para fazer

- **Lançar hora extra** com data, início, término, intervalo e descrição; cliente e chamado são opcionais. O total, as horas noturnas (22h–5h) e a virada de dia são calculados na hora.
- **Escolher o tipo de cada hora extra**: 50%, 100% ou tipos que você criar, como sobreaviso. Em domingos e feriados o tipo 100% já vem sugerido.
- **Lançar compensações** (folgas e saídas antecipadas), que descontam do saldo acumulado.
- **Ver o painel** com o total do mês e do ano, os dias com hora extra, o saldo, a evolução dos últimos 12 meses, a divisão por tipo, um calendário do mês e os últimos lançamentos.
- **Consultar o histórico** completo, com filtros por mês, ano, período, tipo e texto. Cada lançamento pode ser editado, duplicado ou excluído.
- **Gerar relatórios** e exportá-los em PDF, Excel (CSV) ou texto.
- **Cadastrar feriados locais**. Os feriados nacionais já são automáticos.
- **Fazer backup e restaurar** seus dados.
- **Usar tema claro, escuro ou automático.**

Atalhos: **N** abre um novo lançamento e **Ctrl+Enter** salva o formulário.

## Onde ficam os dados

Os dados ficam em `%LOCALAPPDATA%\HorasExtras\horas_extras.json`, fora da pasta do programa. Por isso atualizar, reinstalar ou desinstalar o programa não apaga nada.

- Cada alteração é gravada na hora, de forma atômica, e o estado anterior é guardado em `horas_extras.json.bak`.
- Um backup automático é criado por dia em `backups\`, e o programa mantém os últimos 30.
- Em **Configurações → Backup e dados** você pode baixar um backup, restaurar um backup (o estado atual é guardado antes) e abrir a pasta dos dados.

### Vindo da versão 1

Na primeira execução, o programa importa sozinho o `horas_extras.dat` se ele estiver na pasta de dados ou na pasta do executável. Se não estiver, use **Configurações → Backup e dados → Importar horas_extras.dat**. Importar o mesmo arquivo de novo não duplica os lançamentos.

## Para desenvolvedores

Para gerar o executável, você precisa de JDK 21+ com `jpackage` e de Inno Setup 6 (este último só para o instalador).

```powershell
.\build.ps1                 # compila, testa, gera o .exe com Java embutido, o zip e o instalador
.\build.ps1 -SkipInstaller  # sem o instalador
.\build.ps1 -Dev            # compila, testa e roda direto (lê a interface de src\main\resources)
```

- O código é Java 21 sem dependências externas.
- Um servidor HTTP local, acessível só por `127.0.0.1`, serve a interface (HTML/CSS/JS em `src/main/resources/web`) e a API JSON.
- Os testes ficam em `src/test/java/horasextras/AllTests.java`.
- Opções de linha de comando: `--data <pasta>`, `--port <n>`, `--browser` (abre no navegador padrão) e `--headless`.
