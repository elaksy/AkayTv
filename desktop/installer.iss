; AkayTV Windows kurulumu (kullanıcıya özel, yönetici izni istemez)
#ifndef AppVersion
  #define AppVersion "1.0.0"
#endif
[Setup]
AppId={{8C6A4B7E-3F1D-4E55-9B5E-7A1CAD000001}
AppName=AkayTV
AppVersion={#AppVersion}
AppPublisher=Akay
DefaultDirName={localappdata}\Programs\AkayTV
DefaultGroupName=AkayTV
DisableProgramGroupPage=yes
DisableDirPage=yes
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir=build\installer
OutputBaseFilename=AkayTV-Kurulum
SetupIconFile=icon.ico
UninstallDisplayIcon={app}\AkayTV.exe
Compression=lzma2/max
SolidCompression=yes
CloseApplications=yes
WizardStyle=modern

[Languages]
Name: "tr"; MessagesFile: "compiler:Languages\Turkish.isl"

[Tasks]
Name: "desktopicon"; Description: "Masaüstüne kısayol oluştur"

[InstallDelete]
; Güncellemede eski sürümün kütüphaneleri kalmasın
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"
Type: filesandordirs; Name: "{app}\vlc"

[Files]
Source: "build\compose\binaries\main\app\AkayTV\*"; DestDir: "{app}"; Flags: recursesubdirs createallsubdirs ignoreversion

[Icons]
Name: "{group}\AkayTV"; Filename: "{app}\AkayTV.exe"
Name: "{userdesktop}\AkayTV"; Filename: "{app}\AkayTV.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\AkayTV.exe"; Description: "AkayTV'yi aç"; Flags: nowait postinstall skipifsilent
; Uygulama içi güncelleme sessiz kurar; bitince yeni sürüm kendiliğinden açılır
Filename: "{app}\AkayTV.exe"; Flags: nowait; Check: ShouldRelaunch

[Code]
function ShouldRelaunch: Boolean;
begin
  Result := WizardSilent and (ExpandConstant('{param:NORELAUNCH|0}') <> '1');
end;
