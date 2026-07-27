param(
    [string]$OutputDirectory = "release",
    [string]$Version = (Get-Date -Format "yyyyMMdd-HHmmss")
)

$ErrorActionPreference = "Stop"
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$outputCandidate = if ([System.IO.Path]::IsPathRooted($OutputDirectory)) {
    $OutputDirectory
} else {
    Join-Path $projectRoot $OutputDirectory
}
$outputPath = [System.IO.Path]::GetFullPath($outputCandidate)
$tempBase = [System.IO.Path]::GetTempPath()
$stagePath = Join-Path $tempBase ("resume-screener-package-" + [Guid]::NewGuid().ToString("N"))
$packageRoot = Join-Path $stagePath "resume-screener"
$archiveName = "resume-screener-$Version.tar.gz"
$archivePath = Join-Path $outputPath $archiveName

try {
    New-Item -ItemType Directory -Force -Path $packageRoot | Out-Null
    New-Item -ItemType Directory -Force -Path $outputPath | Out-Null

    $rootFiles = @(
        ".dockerignore", ".env.example", ".gitignore", "Dockerfile",
        "docker-compose.yml", "pom.xml"
    )
    foreach ($file in $rootFiles) {
        $source = Join-Path $projectRoot $file
        if (Test-Path -LiteralPath $source) {
            Copy-Item -LiteralPath $source -Destination (Join-Path $packageRoot $file) -Force
        }
    }
    Get-ChildItem -LiteralPath $projectRoot -Filter "*.md" -File | ForEach-Object {
        Copy-Item -LiteralPath $_.FullName -Destination (Join-Path $packageRoot $_.Name) -Force
    }

    foreach ($directory in @("src", "frontend", "deploy")) {
        Copy-Item -LiteralPath (Join-Path $projectRoot $directory) `
            -Destination (Join-Path $packageRoot $directory) -Recurse -Force
    }

    $excluded = @(
        (Join-Path $packageRoot "frontend\node_modules"),
        (Join-Path $packageRoot "frontend\dist"),
        (Join-Path $packageRoot "target"),
        (Join-Path $packageRoot "uploads"),
        (Join-Path $packageRoot "data"),
        (Join-Path $packageRoot ".env")
    )
    foreach ($path in $excluded) {
        if (Test-Path -LiteralPath $path) {
            $resolved = [System.IO.Path]::GetFullPath($path)
            if (-not $resolved.StartsWith($packageRoot, [System.StringComparison]::OrdinalIgnoreCase)) {
                throw "Refusing to remove path outside package staging directory: $resolved"
            }
            Remove-Item -LiteralPath $resolved -Recurse -Force
        }
    }

    if (Test-Path -LiteralPath $archivePath) {
        Remove-Item -LiteralPath $archivePath -Force
    }
    & tar.exe -czf $archivePath -C $stagePath "resume-screener"
    if ($LASTEXITCODE -ne 0) { throw "tar failed with exit code $LASTEXITCODE" }

    $hash = (Get-FileHash -LiteralPath $archivePath -Algorithm SHA256).Hash.ToLowerInvariant()
    $checksumPath = "$archivePath.sha256"
    [System.IO.File]::WriteAllText($checksumPath, "$hash  $archiveName`n", [System.Text.UTF8Encoding]::new($false))

    Copy-Item -LiteralPath (Join-Path $projectRoot "deploy\update-deploy.sh") `
        -Destination (Join-Path $outputPath "update-deploy.sh") -Force
    Write-Output "ARCHIVE=$archivePath"
    Write-Output "SHA256=$checksumPath"
    Write-Output "UPDATER=$(Join-Path $outputPath 'update-deploy.sh')"
}
finally {
    if (Test-Path -LiteralPath $stagePath) {
        Remove-Item -LiteralPath $stagePath -Recurse -Force
    }
}
