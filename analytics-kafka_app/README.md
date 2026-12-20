# DS Lab Analytics

Ubuntu με JDK 21, Docker Compose v2 και προαιρετικά ngrok. 
Οι εντολές εκτελούνται από τη ρίζα του έργου.

Αν τρέχει η προηγούμενη έκδοση με Java containers, 
δώσε πρώτα `docker compose down` από τον φάκελο εκείνης της έκδοσης 
για να ελευθερωθούν οι θύρες και να σταματήσουν οι παλιοί workers.

## Εκκίνηση

```bash
chmod +x ./mvnw
docker compose up -d --wait kafka
```

Άνοιξε ένα τερματικό **για κάθε γραμμή**, με την παρακάτω σειρά. 
Περίμενε να ανοίξει το Eureka πριν ξεκινήσεις το API. 
Το πρώτο API δημιουργεί τα δύο topics με έξι partitions 
και τα logs κάθε Java εφαρμογής εμφανίζονται στο δικό της τερματικό.

```bash
./mvnw -pl website spring-boot:run

./mvnw -pl registry spring-boot:run
./mvnw -pl gateway spring-boot:run

./mvnw -pl analytics-api spring-boot:run -Dspring-boot.run.arguments=--server.port=8101
./mvnw -pl analytics-api spring-boot:run -Dspring-boot.run.arguments=--server.port=8102
./mvnw -pl analytics-api spring-boot:run -Dspring-boot.run.arguments=--server.port=8103
./mvnw -pl analytics-admin spring-boot:run

WORKER_NAME=worker-1 ./mvnw -pl analytics-worker spring-boot:run
WORKER_NAME=worker-2 ./mvnw -pl analytics-worker spring-boot:run
WORKER_NAME=worker-3 ./mvnw -pl analytics-worker spring-boot:run
WORKER_NAME=worker-4 ./mvnw -pl analytics-worker spring-boot:run
WORKER_NAME=worker-5 ./mvnw -pl analytics-worker spring-boot:run
WORKER_NAME=worker-6 ./mvnw -pl analytics-worker spring-boot:run
```

| Άνοιξε | Τι θα δεις |
|---|---|
| http://localhost:8761/ | Eureka. Περίμενε να εμφανιστεί το `analytics-api:8101`. |
| http://localhost:8080/ | Σελίδα επισκέπτη μέσω gateway. Η ανανέωση κρατά το ίδιο ID και στέλνει ένα νέο page view. |
| http://localhost:8081/admin | Replicas, ανάθεση partitions, προβολές ανά επισκέπτη και παραλαβές API. Η σελίδα ενημερώνεται με SSE. |

## Πρόσβαση από τα κινητά

Αν είναι η πρώτη χρήση του ngrok, ρύθμισε μία φορά το token του λογαριασμού σου. Αντικατάστησε το placeholder.

```bash
ngrok config add-authtoken 'stfLNn116qNcNJPJypkQ_4roikPN3m5g9FdLTM68kK'
```

```bash
ngrok http 8080
```

Δώσε το **HTTPS forwarding URL** στους φοιτητές. Το HTML, το `/analytics.js` και το `POST /events` περνούν από το ίδιο hostname. Το analytics επιστρέφει το cookie στην απόκριση του script. Το admin και το Eureka ανοίγουν τοπικά.

## Επιθεώρηση και τερματισμός

Διάλεξε όποια εντολή χρειάζεσαι. 
Με `Ctrl+C` κλείνεις τη σύνδεση SSE ή την παρακολούθηση των logs.

```bash
curl -N http://localhost:8081/admin/events
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --describe --group visitor-workers
docker compose logs -f kafka
```

Σταμάτησε τις Java εφαρμογές και το ngrok με `Ctrl+C` στα τερματικά τους. Για να κλείσεις το Kafka διατηρώντας τα δεδομένα του:

```bash
docker compose down
```

## Μορφοποίηση και build

Το root POM ορίζει Spotless με Palantir για όλα τα modules. Η πρώτη εντολή μορφοποιεί, η δεύτερη ελέγχει και η τρίτη χτίζει τα JARs και περιλαμβάνει τον ίδιο έλεγχο.

```bash
./mvnw spotless:apply
./mvnw spotless:check
./mvnw verify
```
