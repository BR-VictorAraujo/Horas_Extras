; Instalador do Horas Extras (Inno Setup 6).
; Gerado pelo build.ps1 — não é necessário editar à mão. Valores recebidos por /D:
;   AppVersion, SourceDir (imagem do jpackage), OutputDir, IconFile

#ifndef AppVersion
  #define AppVersion "2.0.1"
#endif
; AppId fixo: atualizações substituem a instalação anterior sem duplicar.
; Só os testes do instalador passam outro /DAppGuid e /DAppTitle, para não mexer na instalação real.
#ifndef AppGuid
  #define AppGuid "6F1C7E2A-4B8D-4C1E-9A57-3E2D0B9C8A41"
#endif
#ifndef AppTitle
  #define AppTitle "Horas Extras"
#endif

[Setup]
AppId={{{#AppGuid}}
AppName={#AppTitle}
AppVersion={#AppVersion}
AppVerName={#AppTitle} {#AppVersion}
AppPublisher=Horas Extras
DefaultDirName={autopf}\{#AppTitle}
DefaultGroupName={#AppTitle}
DisableProgramGroupPage=yes
; a primeira pergunta é sempre o local da instalação, também na atualização, com a pasta atual preenchida
DisableDirPage=no
UsePreviousAppDir=yes
SetupLogging=yes
; instala por usuário, sem precisar de administrador; para todos os usuários, abrir com /ALLUSERS
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=commandline
OutputDir={#OutputDir}
OutputBaseFilename=HorasExtras-{#AppVersion}-Instalador
SetupIconFile={#IconFile}
UninstallDisplayIcon={app}\HorasExtras.exe
UninstallDisplayName={#AppTitle}
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
; o programa aberto é detectado em [Code], pelo próprio arquivo, sem listar processos
CloseApplications=no
; atualiza o ícone dos atalhos, que o Windows guarda em cache
ChangesAssociations=yes

[Languages]
Name: "brazilianportuguese"; MessagesFile: "compiler:Languages\BrazilianPortuguese.isl"

[Tasks]
Name: "desktopicon"; Description: "Criar atalho na área de trabalho"; GroupDescription: "Atalhos:"

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "{#IconFile}"; DestDir: "{app}"; DestName: "HorasExtras.ico"; Flags: ignoreversion

[InstallDelete]
; remove arquivos de versões antigas do runtime antes de copiar os novos
Type: filesandordirs; Name: "{app}\runtime"
Type: filesandordirs; Name: "{app}\app"

[Icons]
Name: "{group}\{#AppTitle}"; Filename: "{app}\HorasExtras.exe"; IconFilename: "{app}\HorasExtras.ico"
Name: "{group}\Desinstalar {#AppTitle}"; Filename: "{uninstallexe}"
Name: "{autodesktop}\{#AppTitle}"; Filename: "{app}\HorasExtras.exe"; IconFilename: "{app}\HorasExtras.ico"; Tasks: desktopicon

[Run]
Filename: "{app}\HorasExtras.exe"; Description: "Abrir o Horas Extras agora"; Flags: nowait postinstall skipifsilent; BeforeInstall: LogStep('Exec (sem aguardar): HorasExtras.exe')

[Messages]
brazilianportuguese.FinishedLabel=O Horas Extras foi instalado.%n%nSeus dados ficam em %LOCALAPPDATA%\HorasExtras e são preservados em atualizações e desinstalações.

[Code]
const
  GENERIC_WRITE = $40000000;
  OPEN_EXISTING = 3;
  INVALID_HANDLE = $FFFFFFFF;
  ERROR_SHARING_VIOLATION = 32;

function CreateFileW(lpFileName: String; dwDesiredAccess, dwShareMode, lpSecurityAttributes,
  dwCreationDisposition, dwFlagsAndAttributes: Cardinal; hTemplateFile: THandle): THandle;
  external 'CreateFileW@kernel32.dll stdcall';
function CloseHandle(hObject: THandle): Boolean;
  external 'CloseHandle@kernel32.dll stdcall';

{ Uma linha por etapa, gravada na hora: se algo travar, a última linha mostra onde parou.
  Fica em %ProgramData%\HorasExtras\logs\instalador, sem precisar de /LOG. }
procedure LogStep(Text: String);
var
  Dir, Base: String;
  Lines: TArrayOfString;
begin
  Log(Text);
  Dir := ExpandConstant('{commonappdata}\HorasExtras\logs\instalador');
  ForceDirectories(Dir);
  Base := Dir + '\instalador-' + GetDateTimeString('yyyy/mm/dd', '-', ':');
  SetArrayLength(Lines, 1);
  Lines[0] := GetDateTimeString('hh:nn:ss', '-', ':') + '  ' + Text;
  { o arquivo do dia pode ter sido criado por outro usuário do computador }
  if not SaveStringsToUTF8File(Base + '.log', Lines, True) then
    SaveStringsToUTF8File(Base + '-' + GetUserNameString + '.log', Lines, True);
end;

function YesNo(Value: Boolean): String;
begin
  if Value then Result := 'sim' else Result := 'não';
end;

{ Em uso = o Windows recusa abrir o executável instalado para escrita. }
function AppIsOpen: Boolean;
var
  Exe: String;
  Handle: THandle;
  Error: Integer;
begin
  Result := False;
  Exe := ExpandConstant('{app}\HorasExtras.exe');
  if not FileExists(Exe) then
  begin
    LogStep('Programa aberto? não há executável em ' + Exe);
    Exit;
  end;
  Handle := CreateFileW(Exe, GENERIC_WRITE, 0, 0, OPEN_EXISTING, 0, 0);
  if Handle = INVALID_HANDLE then
  begin
    Error := DLLGetLastError;
    Result := Error = ERROR_SHARING_VIOLATION;
    LogStep('Programa aberto? ' + YesNo(Result) + ' (erro ' + IntToStr(Error) + ')');
  end
  else
  begin
    CloseHandle(Handle);
    LogStep('Programa aberto? não');
  end;
end;

{ Pede para fechar o programa e tenta de novo. Falso = o usuário desistiu (ou modo silencioso). }
function WaitAppClosed: Boolean;
begin
  Result := True;
  while AppIsOpen do
    if SuppressibleMsgBox('O Horas Extras está aberto. Feche a janela do programa e clique em Repetir.',
      mbError, MB_RETRYCANCEL, IDCANCEL) <> IDRETRY then
    begin
      LogStep('Cancelado: o programa continua aberto');
      Result := False;
      Exit;
    end;
end;

function InitializeSetup: Boolean;
begin
  LogStep('==== Instalador {#AppTitle} {#AppVersion} | Windows ' + GetWindowsVersionString
    + ' | administrador: ' + YesNo(IsAdmin) + ' | para todos: ' + YesNo(IsAdminInstallMode)
    + ' | silencioso: ' + YesNo(WizardSilent));
  Result := True;
end;

procedure CurPageChanged(CurPageID: Integer);
var
  Name: String;
begin
  case CurPageID of
    wpSelectDir: Name := 'local da instalação (' + WizardDirValue + ')';
    wpSelectTasks: Name := 'atalhos';
    wpReady: Name := 'pronto para instalar';
    wpPreparing: Name := 'preparando';
    wpInstalling: Name := 'instalando';
    wpFinished: Name := 'concluído';
  else
    Name := IntToStr(CurPageID);
  end;
  LogStep('Página: ' + Name);
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  LogStep('PrepareToInstall: início | pasta: ' + ExpandConstant('{app}'));
  if not WaitAppClosed then
    Result := 'O Horas Extras está aberto. Feche a janela do programa e tente de novo.';
  LogStep('PrepareToInstall: fim');
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  case CurStep of
    ssInstall: LogStep('Cópia dos arquivos: início');
    ssPostInstall: LogStep('Cópia dos arquivos, atalhos e registro: fim');
    ssDone: LogStep('Instalação concluída');
  end;
end;

procedure DeinitializeSetup;
begin
  LogStep('Instalador encerrado');
end;

function InitializeUninstall: Boolean;
begin
  LogStep('==== Desinstalador {#AppTitle} {#AppVersion} | administrador: ' + YesNo(IsAdmin)
    + ' | silencioso: ' + YesNo(UninstallSilent) + ' | pasta: ' + ExpandConstant('{app}'));
  Result := WaitAppClosed;
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
begin
  case CurUninstallStep of
    usUninstall: LogStep('Remoção dos arquivos: início');
    usPostUninstall: LogStep('Remoção dos arquivos: fim');
    usDone: LogStep('Desinstalação concluída (os dados em %LOCALAPPDATA%\HorasExtras foram mantidos)');
  end;
end;
