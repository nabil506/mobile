@echo off
setlocal
cd /d "%~dp0"

echo ==================================================
echo  Student Task Manager - Backend API Launcher
echo ==================================================

REM Cari executable PHP (PATH atau XAMPP)
where php >nul 2>nul
if %errorlevel%==0 (
    set "PHP_BIN=php"
) else if exist "C:\xampp\php\php.exe" (
    set "PHP_BIN=C:\xampp\php\php.exe"
) else (
    echo [ERROR] PHP tidak ditemukan di PATH maupun C:\xampp\php\php.exe
    pause
    exit /b 1
)

REM Cek apakah MySQL sudah berjalan di port 3306; jika belum, jalankan MySQL XAMPP
netstat -ano | findstr ":3306 " | findstr "LISTENING" >nul 2>nul
if %errorlevel% neq 0 (
    if exist "C:\xampp\mysql\bin\mysqld.exe" (
        echo [INFO] Menjalankan MySQL XAMPP...
        start "MySQL-XAMPP" /B "C:\xampp\mysql\bin\mysqld.exe" --defaults-file="C:\xampp\mysql\bin\my.ini" --standalone
        timeout /t 2 /nobreak >nul
    ) else (
        echo [PERINGATAN] MySQL belum menyala. Pastikan MySQL di XAMPP/Laragon sudah Start.
    )
) else (
    echo [OK] MySQL sudah berjalan di port 3306.
)

REM Jalankan listener IPv6 [::1]:8080 untuk Postman (http://localhost:8080)
netstat -ano | findstr "\[::1\]:8080" | findstr "LISTENING" >nul 2>nul
if %errorlevel% neq 0 (
    echo [INFO] Menjalankan PHP IPv6 listener di http://[::1]:8080 ...
    start "STM-API-IPv6" /B "%PHP_BIN%" -S [::1]:8080 backend/index.php
) else (
    echo [OK] PHP IPv6 listener sudah berjalan di [::1]:8080.
)

echo.
echo Server siap diakses dari:
echo   - Postman / Browser : http://localhost:8080  atau  http://127.0.0.1:8080
echo   - Emulator Android  : http://10.0.2.2:8080
echo.
echo Tekan Ctrl+C untuk menghentikan server IPv4.
echo ==================================================

REM Jalankan listener IPv4 0.0.0.0:8080 untuk Emulator (10.0.2.2:8080) dan 127.0.0.1:8080
"%PHP_BIN%" -S 0.0.0.0:8080 backend/index.php
