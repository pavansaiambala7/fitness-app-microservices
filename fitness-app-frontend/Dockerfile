FROM node:20-alpine AS build
WORKDIR /build

COPY package*.json ./
RUN npm ci

COPY . .
# Vite inlines env vars at build time, so the API base URL has to be a build arg.
ARG VITE_API_BASE_URL=http://localhost:8080/api
ARG VITE_KEYCLOAK_URL=http://localhost:8181
ARG VITE_REDIRECT_URI=http://localhost:5173
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL
ENV VITE_KEYCLOAK_URL=$VITE_KEYCLOAK_URL
ENV VITE_REDIRECT_URI=$VITE_REDIRECT_URI
RUN npm run build

FROM nginx:1.27-alpine
COPY --from=build /build/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
