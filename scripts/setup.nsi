Unicode true
!include "MUI2.nsh"
Name "Isolandis"
OutFile "..\dist\Isolandis-Windows-Setup-x64.exe"
InstallDir "$LOCALAPPDATA\Programs\Isolandis"
RequestExecutionLevel user
SetCompressor /SOLID zlib
!define MUI_ICON "..\assets\icon.ico"
!define MUI_ABORTWARNING
!define MUI_FINISHPAGE_RUN "$INSTDIR\Isolandis.exe"
!define UNKEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\Isolandis"
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_COMPONENTS
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"
Section "Isolandis ${VERSION}" Core
 SectionIn RO
 SetOutPath "$INSTDIR"
 File /r "..\dist\Isolandis-win32-x64\*.*"
 WriteUninstaller "$INSTDIR\Uninstall.exe"
 CreateShortcut "$SMPROGRAMS\Isolandis.lnk" "$INSTDIR\Isolandis.exe"
 WriteRegStr HKCU "${UNKEY}" "DisplayName" "Isolandis"
 WriteRegStr HKCU "${UNKEY}" "DisplayVersion" "${VERSION}"
 WriteRegStr HKCU "${UNKEY}" "Publisher" "wa-ys"
 WriteRegStr HKCU "${UNKEY}" "DisplayIcon" "$INSTDIR\Isolandis.exe"
 WriteRegStr HKCU "${UNKEY}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
SectionEnd
Section /o "Desktop shortcut" Desktop
 CreateShortcut "$DESKTOP\Isolandis.lnk" "$INSTDIR\Isolandis.exe"
SectionEnd
Section "Uninstall"
 !include "..\.stage\uninstall.nsh"
 Delete "$INSTDIR\Uninstall.exe"
 RMDir "$INSTDIR"
 Delete "$SMPROGRAMS\Isolandis.lnk"
 Delete "$DESKTOP\Isolandis.lnk"
 DeleteRegKey HKCU "${UNKEY}"
SectionEnd
