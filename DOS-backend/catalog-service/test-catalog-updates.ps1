param([string]$Docker = 'docker')

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Net.Http
$client = [System.Net.Http.HttpClient]::new()
$client.Timeout = [TimeSpan]::FromSeconds(20)
$run = 'bazar-catalog-check-' + [Guid]::NewGuid().ToString('N').Substring(0, 12)
$catalog = "$run-catalog"
$order = "$run-order"
$frontend = "$run-frontend"
$started = @()
$networkCreated = $false

function Invoke-Docker {
    & $Docker @args
    if ($LASTEXITCODE -ne 0) { throw "Docker command failed: $args" }
}

function Start-Request($Method, $Url, $Body = $null) {
    $request = [System.Net.Http.HttpRequestMessage]::new(
        [System.Net.Http.HttpMethod]::new($Method), $Url)
    if ($null -ne $Body) {
        $request.Content = [System.Net.Http.StringContent]::new(
            $Body, [Text.Encoding]::UTF8, 'application/json')
    }
    [pscustomobject]@{ Request = $request; Pending = $client.SendAsync($request) }
}

function Receive-Response($Call) {
    try {
        $response = $Call.Pending.GetAwaiter().GetResult()
        try {
            $body = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
            [pscustomobject]@{ Status = [int]$response.StatusCode; Json = ($body | ConvertFrom-Json) }
        } finally {
            $response.Dispose()
        }
    } finally {
        $Call.Request.Dispose()
    }
}

function Request($Method, $Url, $Body = $null) {
    Receive-Response (Start-Request $Method $Url $Body)
}

function Assert-Equal($Actual, $Expected, $Label) {
    if ($Actual -cne $Expected) {
        throw "$Label expected [$Expected], got [$Actual]"
    }
}

function Assert-Error($Result, $Status, $Code) {
    Assert-Equal $Result.Status $Status "$Code HTTP status"
    Assert-Equal $Result.Json.code $Code 'Error code'
}

function Wait-Health($Base) {
    for ($i = 0; $i -lt 30; $i++) {
        try {
            if ((Request GET "$Base/health").Status -eq 200) { return }
        } catch {
            # The server can refuse connections while SQLite and Spark start.
        }
        Start-Sleep -Seconds 1
    }
    throw "Health check timed out for $Base"
}

try {
    $backend = Split-Path -Parent $PSScriptRoot
    $catalogJar = (Resolve-Path -LiteralPath "$backend/catalog-service/target/catalog-service-1.0-SNAPSHOT.jar").Path
    $orderJar = (Resolve-Path -LiteralPath "$backend/order-service/target/order-service-1.0-SNAPSHOT.jar").Path
    $frontendJar = (Resolve-Path -LiteralPath "$backend/frontend-service/target/frontend-service-1.0-SNAPSHOT.jar").Path
    $null = Invoke-Docker network create $run
    $networkCreated = $true
    $null = Invoke-Docker run -d --rm --name $catalog --network $run --network-alias catalog `
        --tmpfs /data -e CATALOG_DB_PATH=/data/catalog.db -p '127.0.0.1::8091' `
        --mount "type=bind,source=$catalogJar,target=/app/app.jar,readonly" bazar-catalog
    $started += $catalog
    $null = Invoke-Docker run -d --rm --name $order --network $run --network-alias order `
        --tmpfs /data -e ORDER_DB_PATH=/data/orders.db -e CATALOG_URL=http://catalog:8091 `
        -p '127.0.0.1::8092' `
        --mount "type=bind,source=$orderJar,target=/app/app.jar,readonly" bazar-order
    $started += $order
    $null = Invoke-Docker run -d --rm --name $frontend --network $run `
        -e CATALOG_URL=http://catalog:8091 -e ORDER_URL=http://order:8092 -p '127.0.0.1::8090' `
        --mount "type=bind,source=$frontendJar,target=/app/app.jar,readonly" bazar-frontend
    $started += $frontend
    $catalogUrl = 'http://' + (Invoke-Docker port $catalog '8091/tcp')
    $orderUrl = 'http://' + (Invoke-Docker port $order '8092/tcp')
    $frontendUrl = 'http://' + (Invoke-Docker port $frontend '8090/tcp')
    Wait-Health $catalogUrl
    Wait-Health $orderUrl
    Wait-Health $frontendUrl

    $search = Request GET "$frontendUrl/search/distributed%20systems"
    Assert-Equal $search.Status 200 'Search HTTP status'
    Assert-Equal ($search.Json.id -join ',') '1,2,5' 'Distributed systems book IDs'
    $search.Json | ForEach-Object { Write-Output ("{0}: {1}" -f $_.id, $_.title) }
    $details = Request GET "$frontendUrl/info/2"
    Assert-Equal $details.Status 200 'Info HTTP status'
    Assert-Equal $details.Json.price 50 'Seed price'
    Assert-Equal $details.Json.quantity 5 'Seed stock through Frontend'
    Write-Output ("{0}: price {1}, in stock {2}" -f $details.Json.title, $details.Json.price, $details.Json.quantity)

    $book = "$catalogUrl/books/2"
    $info = "$catalogUrl/info/2"
    Assert-Equal (Request GET $info).Json.quantity 5 'Seed stock'

    foreach ($body in @('', '{', '{"quantity":"1"}', '{"quantity":0}',
            '{"quantity":-1}', '{"quantity":1.5}', '{"quantity":2147483648}')) {
        Assert-Error (Request POST "$book/increment" $body) 400 INVALID_QUANTITY
    }
    foreach ($body in @('{}', '{"price":"7"}', '{"price":-1}', '{"price":1e999}',
            '{"price":1e-999}', '{"price":NaN}')) {
        Assert-Error (Request PUT "$book/price" $body) 400 INVALID_PRICE
    }
    Assert-Error (Request POST "$catalogUrl/books/0/increment" '{"quantity":1}') 400 INVALID_BOOK_ID
    Assert-Error (Request PUT "$catalogUrl/books/no/price" '{"price":1}') 400 INVALID_BOOK_ID
    Assert-Error (Request POST "$catalogUrl/books/999/increment" '{"quantity":1}') 404 BOOK_NOT_FOUND
    Assert-Error (Request PUT "$catalogUrl/books/999/price" '{"price":1}') 404 BOOK_NOT_FOUND
    Assert-Error (Request POST "$catalogUrl/books/999/decrement") 404 BOOK_NOT_FOUND
    Assert-Error (Request POST "$book/increment" '{"quantity":2147483647}') 409 STOCK_LIMIT_EXCEEDED
    Assert-Equal (Request GET $info).Json.quantity 5 'Stock after rejected updates'
    Assert-Equal (Request GET $info).Json.price 50 'Price after rejected updates'
    Write-Output 'PASS invalid inputs, nonexistent books, and stock overflow'

    $calls = @(
        Start-Request POST "$book/increment" '{"quantity":2}'
        Start-Request POST "$book/increment" '{"quantity":3}'
        Start-Request PUT "$book/price" '{"price":12.75}'
    )
    foreach ($call in $calls) {
        Assert-Equal (Receive-Response $call).Status 200 'Concurrent update status'
    }
    $updated = Request GET $info
    Assert-Equal $updated.Json.quantity 10 'Stock after concurrent restocks'
    Assert-Equal $updated.Json.price 12.75 'Price after concurrent update'
    $free = Request PUT "$book/price" '{"price":0}'
    Assert-Equal $free.Status 200 'Zero price status'
    Assert-Equal $free.Json.price 0 'Zero price response'
    Assert-Equal $free.Json.quantity 10 'Price update preserves quantity'
    Write-Output 'PASS concurrent restocks and price updates'

    for ($remaining = 9; $remaining -ge 1; $remaining--) {
        $result = Request POST "$book/decrement"
        Assert-Equal $result.Status 200 'Existing decrement HTTP status'
        Assert-Equal $result.Json.quantity $remaining 'Remaining stock'
    }

    $countArgs = @('exec', $order, 'java', '--enable-native-access=ALL-UNNAMED',
        '-cp', '/app/app.jar', 'com.bazar.order.OrderCountCheck')
    Assert-Equal (Invoke-Docker @countArgs) 'Total saved orders: 0' 'Initial isolated order count'
    Assert-Error (Request POST "$frontendUrl/purchase/999") 404 BOOK_NOT_FOUND
    $purchases = @(
        Start-Request POST "$frontendUrl/purchase/2"
        Start-Request POST "$frontendUrl/purchase/2"
    )
    $results = @($purchases | ForEach-Object { Receive-Response $_ })
    Assert-Equal (($results.Status | Sort-Object) -join ',') '201,409' 'Purchase statuses'
    $receipt = $results | Where-Object Status -eq 201
    Assert-Equal $receipt.Json.orderId 1 'Receipt ID'
    Assert-Equal $receipt.Json.title 'RPCs for Noobs' 'Receipt title'
    Assert-Equal $receipt.Json.quantity 0 'Receipt remaining quantity'
    Assert-Error ($results | Where-Object Status -eq 409) 409 OUT_OF_STOCK
    Assert-Error (Request POST "$book/decrement") 409 OUT_OF_STOCK
    Assert-Equal (Request GET $info).Json.quantity 0 'Final stock'
    Assert-Equal (Invoke-Docker @countArgs) 'Total saved orders: 1' 'Final isolated order count'
    $orderLog = @(Invoke-Docker logs $order)
    $purchaseLog = @($orderLog | Where-Object { $_ -ceq "bought book $($receipt.Json.title)" })
    Assert-Equal $purchaseLog.Count 1 'Successful purchase log count'
    $purchaseLog
    (Invoke-Docker logs $catalog) | Where-Object { $_ -like 'Catalog search returned *' } | Select-Object -First 1
    (Invoke-Docker logs $frontend) | Where-Object { $_ -like 'Frontend * returned HTTP *' }
    Write-Output 'PASS decrement, insufficient stock, and concurrent last-copy purchases'
} finally {
    $client.Dispose()
    try {
        if ($started.Count) { Invoke-Docker stop @started | Out-Null }
    } finally {
        if ($networkCreated) { Invoke-Docker network rm $run | Out-Null }
    }
}
