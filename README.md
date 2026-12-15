# DMS – Sprint 5

Docker Desktop mit Linux-Containern starten und im Projektverzeichnis ausführen.

```powershell
docker compose build
docker compose up -d --wait
docker compose ps
```

Die Oberfläche ist unter `http://localhost` erreichbar. Im Formular **New Document** kann eine PDF mit bis zu 20 MiB ausgewählt werden. Der Upload lässt sich auch direkt testen. Dazu eine PDF als `beispiel.pdf` im Arbeitsverzeichnis verwenden.

```powershell
curl.exe -i -F "title=OCR-Test" -F "file=@beispiel.pdf;type=application/pdf" http://localhost/api/documents
docker compose logs --tail 30 ocr-worker
```

Die API antwortet mit `201 Created` und einem `Location`-Header. Die Texterkennung läuft im Hintergrund. Nach der Verarbeitung protokolliert der Worker `Completed OCR for document <id>` mit Seitenzahl und Pfad zum Ergebnis. In der MinIO-Konsole unter `http://localhost:9090` liegt die PDF im Bucket `documents`. Der erkannte UTF-8-Text liegt im gleichen Bucket unter `ocr/<storage-key>.txt`.

## GenAI-Zusammenfassung

Nach der Texterkennung schickt der `genai-worker` den Text an Google Gemini. Dafür vor dem ersten Start einen API-Key unter <https://aistudio.google.com/apikey> erstellen und in die Datei `.env` eintragen.

```powershell
Copy-Item .env.example .env
notepad .env
docker compose up -d --build --wait
docker compose logs --tail 30 genai-worker
```

Der Ablauf über RabbitMQ (Konsole unter `http://localhost:15672`, Anmeldung mit `dms_user` / `dms_password`):

| Schritt | Exchange/Queue | Sender | Empfänger |
|---|---|---|---|
| PDF hochgeladen | `document.created` | backend | ocr-worker |
| Text erkannt | `document.ocr.completed` (Fanout) → `document.genai` | ocr-worker | genai-worker |
| Text erkannt | `document.ocr.completed` (Fanout) → `document.indexing` | ocr-worker | genai-worker |
| Zusammenfassung fertig oder fehlgeschlagen | `document.summary` | genai-worker | backend |

Vorübergehende Fehler der API (Timeout, HTTP 429 und 5xx) wiederholt der Worker nach 5, 15 und 45 Sekunden. Danach liegt die Nachricht in `document.genai.failed`. Dauerhafte Fehler wie ein ungültiger API-Key werden sofort als `FAILED` gemeldet. Ohne API-Key laufen Upload und OCR normal weiter.

Das Backend speichert das Ergebnis in den Spalten `summary` und `summary_status` (`PENDING`, `COMPLETED` oder `FAILED`) der Tabelle `documents`.

```powershell
curl.exe -s http://localhost:8080/api/documents/1
docker compose exec postgres psql -U db_user -d document_db -c "select id, title, summary_status, summary from documents;"
```

## Volltextsuche mit Elasticsearch

Der `genai-worker` speichert den erkannten Text außerdem in Elasticsearch (Index `documents`). Das Indexing hat eine eigene Queue und funktioniert deshalb auch ohne Gemini. Es wird ebenfalls bis zu dreimal wiederholt, danach liegt die Nachricht in `document.indexing.failed`.

```powershell
curl.exe -s "http://localhost:9200/documents/_search?q=content:Hello&pretty"
```

Die Suche läuft über das Backend. Sie durchsucht Titel, Beschreibung und Inhalt und findet auch Wörter mit kleinen Tippfehlern.

```powershell
curl.exe -s "http://localhost:8080/api/documents/search?q=Hello"
```

## Smartphone-App

Die App in `mobile-app` (Expo / React Native) zeigt Dokumente mit Zusammenfassung an, durchsucht sie, lädt PDFs hoch und löscht Dokumente. Sie greift wie der Browser über Port 80 auf das System zu.

1. Node.js 22 oder neuer auf dem PC und **Expo Go** (aktuelle Version aus dem App Store oder Play Store) auf dem Handy installieren.
2. PC und Handy mit demselben WLAN verbinden und die Container starten.
3. Die App starten und den QR-Code scannen (Android: in Expo Go, iPhone: mit der Kamera).

```powershell
cd mobile-app
npm ci
npx expo start
```

Die App verwendet automatisch die IP-Adresse des PCs, von dem sie geladen wurde. Unter **Settings** (Zahnrad) lässt sich die Adresse ändern.

Falls die App den Server nicht erreicht, am Handy im Browser `http://<IP-des-PCs>` öffnen. Lädt die Seite nicht, blockiert meist die Windows-Firewall oder das WLAN (z.B. im Campus-Netz) die Verbindung. Dann hilft ein Hotspot. Wer in Expo Go angemeldet ist, muss sich eventuell auch am PC mit `npx expo login` anmelden.
