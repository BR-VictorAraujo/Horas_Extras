; Instalador do Horas Extras (Inno Setup 6).
; Gerado pelo build.ps1 — não é necessário editar à mão. Valores recebidos por /D:
;   AppVersion, SourceDir (imagem do jpackage), OutputDir, IconFile

#ifndef AppVersion
  #define AppVersion "2.0.0"
#endif

[Setup]
; AppId fixo: atualizações substituem a instalação anterior sem duplicar
AppId={{6F1C7E2A-4B8D-4C1E-9A57-3E2D0B9C8A41}
AppName=Horas Extras
AppVersion={#AppVersion}
AppVerName=Horas Extras {#AppVersion}
AppPublisher=Horas Extras
DefaultDirName={autopf}\Horas Extras
DefaultGroupName=Horas Extras
DisableProgramGroupPage=yes
DisableDirPage=no
; instala por usuário por padrão (sem precisar de administrador), com opção de instalar para todos
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
OutputDir={#OutputDir}
OutputBaseFilename=HorasExtras-{#AppVersion}-Instalador
SetupIconFile={#IconFile}
UninstallDisplayIcon={app}\HorasExtras.exe
UninstallDisplayName=Horas Extras
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
CloseApplications=yes
RestartApplications=no

[Languages]
Name: "brazilianportuguese"; MessagesFile: "compiler:Languages\BrazilianPortuguese.isl"

[Tasks]
Name: "desktopicon"; Description: "Criar atalho na área de trabalho"; GroupDescription: "Atalhos:"

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[InstallDelete]
; remove arquivos de versões antigas do runtime antes de copiar os novos
Type: filesandordirs; Name: "{app}\runtime"
Type: filesandordirs; Name: "{app}\app"

[Icons]
Name: "{group}\Horas Extras"; Filename: "{app}\HorasExtras.exe"
Name: "{group}\Desinstalar Horas Extras"; Filename: "{uninstallexe}"
Name: "{autodesktop}\Horas Extras"; Filename: "{app}\HorasExtras.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\HorasExtras.exe"; Description: "Abrir o Horas Extras agora"; Flags: nowait postinstall skipifsilent

[Messages]
brazilianportuguese.FinishedLabel=O Horas Extras foi instalado.%n%nSeus dados ficam em %LOCALAPPDATA%\HorasExtras e são preservados em atualizações e desinstalações.
