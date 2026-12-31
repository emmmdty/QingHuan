# Offline negative controls. Only temporary, intentionally invalid examples.
$ErrorActionPreference = 'Stop'
$verify = Join-Path $PSScriptRoot 'verify_public_data.ps1'
$root = [System.IO.Directory]::CreateTempSubdirectory('qinghuan-data-').FullName
$marker = 'dummy' + [guid]::NewGuid().ToString('N')
$fake = 'sk-' + $marker
$header = '-----BEGIN ' + 'PRIVATE KEY-----'

function Write-Probe([string]$Name, [string]$Content) {
    $file = Join-Path $root $Name
    [void][IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($file))
    [IO.File]::WriteAllText($file, $Content)
}

function Assert-Scan([int]$Code, [string[]]$Rules, [switch]$Index) {
    $options = if ($Index) { @() } else { @('-Path', $root) }
    $log = & pwsh -NoProfile -File $verify -Strict @options 2>&1 | Out-String
    if ($log.Contains($marker) -or $log.Contains($header) -or $log.Contains($fake)) {
        throw 'Scanner leaked test material'
    }
    if ($LASTEXITCODE -ne $Code) { throw "Expected exit $Code, got $LASTEXITCODE" }
    foreach ($rule in $Rules) {
        if ($log -notmatch "(?m)^$([regex]::Escape($rule))(?: |\r?$)") { throw "Missing finding for $rule" }
    }
}

try {
    Push-Location -LiteralPath $root
    try {
        git init --quiet
        if ($LASTEXITCODE) { throw 'Cannot prepare temporary index' }
        Write-Probe '.env.example' "API_KEY=`nSECRET=`nRELEASE_KEY_PASSWORD="
        Write-Probe 'example/.env.sample' 'SECRET=""'
        Write-Probe 'sign.properties.example' 'storePassword='
        Write-Probe 'config/blank.properties' "keyPassword    `nstorePassword `t=   `nRELEASE_KEY_PASSWORD : `nname demo`n# keyPassword ignored"
        Write-Probe 'model/safe.json' '{"model":"demo"}'
        Write-Probe 'app/schemas/demo/8.json' '{"version":8}'
        Write-Probe 'gradle.lockfile' 'fixture:demo:1.2'
        Write-Probe 'design-demos/package-lock.json' '{"lockfileVersion":3}'
        $testFile = 'app/src/test/java/com/tuanji/bookkeeping/A10FakeServiceTest.kt'
        Write-Probe $testFile ('val apiKey = "sk-' + 'fake-secret"')
        Assert-Scan 0 @()
        # Check the same ignore rules and forced additions as a real checkout.
        Copy-Item -LiteralPath (Join-Path $PSScriptRoot '../.gitignore') -Destination $root
        $blocked = @(
            'forced.p12', 'private.pfx', 'cert.pem', 'auth.key', 'sign.properties', 'key.properties',
            'secrets/sign/key.properties', 'secrets/empty.json', 'signing.properties', 'keystore.properties',
            '.env.local', 'sample.csv', 'example/file.db-wal', 'file.db-shm', 'file.sqlite3',
            'file.sqlite-journal', 'device-snapshots/demo.tar'
        )
        foreach ($name in $blocked) {
            Write-Probe $name $marker
            git check-ignore --quiet --no-index -- $name
            if ($LASTEXITCODE -ne 0) { throw "Expected ignored path: $name" }
        }
        foreach ($name in '.env.example', 'example/.env.sample', 'app/schemas/demo/8.json', 'gradle.lockfile', 'design-demos/package-lock.json') {
            git check-ignore --quiet --no-index -- $name
            if ($LASTEXITCODE -ne 1) { throw "Unexpected ignored path: $name" }
        }
        $findings = @($blocked | ForEach-Object { "private-path $_" })
        foreach ($field in 'storePassword','keyPassword','RELEASE_KEY_PASSWORD','RELEASE_STORE_PASSWORD','passwd','passphrase','口令','密码') {
            foreach ($separator in '=', '    ', "`t", ' : ') {
                $name = "config/$($findings.Count).properties"
                Write-Probe $name ($field + $separator + $marker)
                $findings += "sensitive-setting $name"
            }
        }
        Write-Probe 'model/safe.json' ('{"api_key":"' + $marker + '"}')
        Write-Probe 'model/other.json' ('{"secret":"' + $marker + '"}')
        Write-Probe '.env.example' ('API_KEY=' + $marker)
        $findings += 'sensitive-setting model/safe.json','sensitive-setting model/other.json','sensitive-setting .env.example'
        Assert-Scan 1 $findings
        Write-Probe 'index-only.txt' $fake
        git add -f -- @blocked config model .env.example index-only.txt
        if ($LASTEXITCODE) { throw 'Cannot stage controls' }
        Write-Probe 'index-only.txt' 'clean in worktree'
        Write-Probe 'model/safe.json' '{}'
        Assert-Scan 1 ($findings + 'token index-only.txt') -Index

        Write-Probe $testFile ('val apiKey = "' + $fake + '"')
        Write-Probe 'contact.txt' ($marker + '@example.invalid')
        Write-Probe 'phone.txt' ('139' + ('0' * 8))
        Write-Probe 'local.txt' ('C:\' + 'Users\' + $marker + '\test')
        Write-Probe 'keys.txt' ($header + $marker)
        Write-Probe 'config.md' ('password="' + $marker + '"')
        Write-Probe 'origin.json' ('{"sourceFile":"' + $marker + '.xlsx"}')
        Write-Probe 'history.txt' ('sourceSha256="' + ('a' * 64) + '"')
        Write-Probe 'auth.txt' ('Bearer ' + $marker)
        Write-Probe 'device-snapshots/hidden.txt' $marker
        Write-Probe 'app/src/test/resources/real-bill/synthetic_manifest.json' '{}'
        Assert-Scan 1 @('email','phone','home-path','token','private-key','credential','source','bearer','private-path','fixture-mismatch','fixture-missing')
        Write-Output 'Public data controls passed'
    } finally {
        Pop-Location
    }
} finally {
    $parent = [IO.Path]::GetFullPath([IO.Path]::GetTempPath()).TrimEnd('\','/')
    $resolved = (Resolve-Path -LiteralPath $root).Path
    if ((Split-Path -Parent $resolved) -ne $parent -or (Split-Path -Leaf $resolved) -notlike 'qinghuan-data-*') {
        throw 'Unexpected temporary directory'
    }
    Remove-Item -LiteralPath $resolved -Recurse -Force
}
