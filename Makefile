.PHONY: up down logs db install backend frontend test build

up:                 ## Build and run the full stack in Docker (http://localhost:3000)
	docker compose up -d --build --wait

down:               ## Stop the Docker stack (data is kept in the postgres-data volume)
	docker compose down

logs:               ## Follow logs of all containers
	docker compose logs -f

db:                 ## Start only PostgreSQL in Docker, for running the apps on the host
	docker compose up -d --wait postgres

install:            ## Install frontend dependencies
	cd frontend && npm install

backend:            ## Run the Spring Boot backend on the host (:8080); needs `make db`
	cd backend && ./mvnw spring-boot:run

frontend:           ## Run the Vite dev server on the host (:5173), proxies /api to :8080
	cd frontend && npm run dev

test:               ## Backend tests (Testcontainers, needs Docker) + frontend lint/type-check
	cd backend && ./mvnw -q test
	cd frontend && npm run lint && npx tsc -b

build:              ## Build backend jar and frontend bundle
	cd backend && ./mvnw -q package -DskipTests
	cd frontend && npm run build
