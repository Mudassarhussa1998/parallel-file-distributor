@echo off
REM Starts the COMBINED app: one window with both a Receive tab and a Send tab.
REM Run this on every PC. Open the Receive tab and click Start Listening, then
REM use the Send tab to send files to other PCs.
java -cp out com.pdc.filedist.app.MainUI
