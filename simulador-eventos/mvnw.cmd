@ECHO OFF
SETLOCAL
IF EXIST "%JAVA_HOME%\bin\java.exe" (
  SET "JAVACMD=%JAVA_HOME%\bin\java.exe"
) ELSE (
  SET "JAVACMD=java"
)
SET "MAVEN_PROJECTBASEDIR=%~dp0"
"%JAVACMD%" -classpath "%MAVEN_PROJECTBASEDIR%\.mvn\wrapper\maven-wrapper.jar" org.apache.maven.wrapper.MavenWrapperMain %*