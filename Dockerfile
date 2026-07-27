# ===== Stage A: 前端构建 =====
FROM node:20-alpine AS frontend
WORKDIR /build
# 国内 npm 镜像，加速并避开 DNS/网络问题
RUN npm config set registry https://registry.npmmirror.com
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build          # 产出 dist/

# ===== Stage B: 后端打包（把前端 dist 放进 static/，同源托管） =====
FROM maven:3.9-eclipse-temurin-21 AS backend
WORKDIR /build
# 国内 Maven 镜像（阿里云），加速依赖下载
RUN mkdir -p /root/.m2 && echo '<settings><mirrors><mirror><id>aliyun</id><name>Aliyun Maven Mirror</name><url>https://maven.aliyun.com/repository/public</url><mirrorOf>central</mirrorOf></mirror></mirrors></settings>' > /root/.m2/settings.xml
COPY pom.xml ./
RUN mvn -q -DskipTests dependency:go-offline
COPY src ./src
# 用构建好的前端覆盖旧 static/index.html（同源托管，无跨域）
COPY --from=frontend /build/dist ./src/main/resources/static
RUN mvn -q -DskipTests package

# ===== Stage C: 运行 =====
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=backend /build/target/resume-screener-1.0.0.jar app.jar
RUN mkdir -p /app/uploads
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar", "--spring.profiles.active=prod"]
