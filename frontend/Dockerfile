FROM node:22-alpine AS ui
WORKDIR /ui
COPY package*.json ./
RUN npm install --no-audit
COPY . .
RUN npm run build
FROM nginx:1.28-alpine
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=ui /ui/dist /usr/share/nginx/html
