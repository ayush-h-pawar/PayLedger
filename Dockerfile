FROM eclipse-temurin:21-jdk
WORKDIR /app
COPY PayLedger.java h2.jar gson.jar ./
COPY web web
RUN javac -cp 'h2.jar:gson.jar' PayLedger.java && mkdir data && chown 10001 data
USER 10001
ENV BIND=0.0.0.0 PORT=8790
VOLUME /app/data
EXPOSE 8790
CMD ["java","-cp",".:h2.jar:gson.jar","PayLedger"]
