# Image de développement : serveur Angular avec rechargement à chaud.
# (En production, le front est un site statique servi par Netlify.)
FROM node:22-alpine
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

COPY . .
EXPOSE 4200
# NG_CONFIGURATION=mock pour travailler sans back-end (mocks MSW).
CMD ["sh", "-c", "npx ng serve --host 0.0.0.0 --port 4200 --configuration ${NG_CONFIGURATION:-development}"]
