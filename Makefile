.PHONY: up down logs db events install backend frontend test build

# Settings for compose and for the backend on the host. .env is created on first use, with a random JWT secret.
-include .env
export

.env:
	sed "s|^JWT_SECRET=.*|JWT_SECRET=$$(openssl rand -hex 32)|" .env.example > .env
	@echo "Created .env with a random JWT_SECRET"

up: .env            ## Build and run the full stack in Docker (http://localhost:3000)
	docker compose up -d --build --wait

down:               ## Stop the Docker stack (data is kept in the postgres-data volume)
	docker compose down

logs:               ## Follow logs of all containers
	docker compose logs -f

db: .env            ## Start PostgreSQL and Kafka in Docker, for running the apps on the host
	docker compose up -d --wait postgres kafka

events:             ## Print every event on the ia.finalized Kafka topic (Ctrl+C to stop)
	docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:19092 \
		--topic ia.finalized --from-beginning --property print.key=true --property print.headers=true

install:            ## Install frontend dependencies
	cd frontend && npm install

backend: .env       ## Run the Spring Boot backend on the host (:8080); needs `make db`
	cd backend && ./mvnw spring-boot:run

frontend:           ## Run the Vite dev server on the host (:5173), proxies /api to :8080
	cd frontend && npm run dev

test:               ## Backend tests (Testcontainers, needs Docker) + frontend lint, type-check and tests
	cd backend && ./mvnw -q test
	cd frontend && npm run lint && npx tsc -b && npm test

build:              ## Build backend jar and frontend bundle
	cd backend && ./mvnw -q package -DskipTests
	cd frontend && npm run build
