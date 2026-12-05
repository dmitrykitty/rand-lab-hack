FROM mcr.microsoft.com/dotnet/aspnet:5.0
WORKDIR /app
COPY . .
USER 1000
ENV ASPNETCORE_URLS=http://+:8080 DOTNET_CLI_HOME=/tmp
CMD ["dotnet", "CrmApi.dll"]
