.\mvnw.cmd package

$jpackage = 'C:\Program Files\Java\jdk-27\bin\jpackage.exe'
New-Item -ItemType Directory -Force target\package-input | Out-Null
Copy-Item target\Translations-0.0.1-SNAPSHOT.jar target\package-input\

& $jpackage --type app-image --name Translations --app-version 0.0.1 `
  --input target\package-input --dest target\dist `
  --main-jar Translations-0.0.1-SNAPSHOT.jar `
  --main-class org.springframework.boot.loader.launch.JarLauncher `
  --add-modules 'java.se,jdk.crypto.ec,jdk.unsupported,jdk.management' `
  --java-options '-Dspring.config.import=optional:file:$ROOTDIR/.env[.properties]'