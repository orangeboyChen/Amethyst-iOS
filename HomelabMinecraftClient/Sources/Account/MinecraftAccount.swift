import Foundation
import CryptoKit
import AuthenticationServices
import Security
import UIKit

enum LoginError: LocalizedError {
    case message(String)
    var errorDescription: String? {
        switch self { case .message(let text): return text }
    }
}

// Match the public Minecraft OAuth configuration used by the Amethyst launcher
// (Natives/AccountListViewController.m and authenticator/MicrosoftAuthenticator.m).
private let clientID = "00000000402b5328"
private let authorizeURL = "https://login.live.com/oauth20_authorize.srf"
private let tokenURL = "https://login.live.com/oauth20_token.srf"
private let scope = "service::user.auth.xboxlive.com::MBI_SSL"
private let redirect = "https://login.live.com/oauth20_desktop.srf"
private let callbackScheme = "ms-xal-" + clientID

private func form(_ items: [String: String]) -> String {
    let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "-._~"))
    return items.sorted { $0.key < $1.key }.map { key, value in
        key + "=" + (value.addingPercentEncoding(withAllowedCharacters: allowed) ?? "")
    }.joined(separator: "&")
}

private func base64url(_ data: Data) -> String {
    data.base64EncodedString().replacingOccurrences(of: "+", with: "-")
        .replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
}

private struct RefreshStore {
    let client: String
    private var query: [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: (Bundle.main.bundleIdentifier ?? "com.nowcent.homelab.minecraftclient") + ".microsoft",
         kSecAttrAccount as String: client]
    }

    func read() -> String? {
        var key = query
        key[kSecReturnData as String] = true
        var item: CFTypeRef?
        guard SecItemCopyMatching(key as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    func save(_ token: String) throws {
        let values: [String: Any] = [
            kSecValueData as String: Data(token.utf8),
            kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        ]
        var status = SecItemUpdate(query as CFDictionary, values as CFDictionary)
        if status == errSecItemNotFound {
            status = SecItemAdd(query.merging(values) { _, new in new } as CFDictionary, nil)
        }
        guard status == errSecSuccess else { throw LoginError.message("无法写入钥匙串，请检查开发签名。") }
    }

    func clear() throws {
        let status = SecItemDelete(query as CFDictionary)
        if status != errSecSuccess && status != errSecItemNotFound {
            throw LoginError.message("钥匙串删除失败。")
        }
    }
}

private final class RejectRedirects: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}

@MainActor
final class MicrosoftLogin: NSObject, ASWebAuthenticationPresentationContextProviding {
    private var session: ASWebAuthenticationSession?
    private let window: UIWindow
    private let store: RefreshStore
    private let network = URLSession(configuration: .ephemeral, delegate: RejectRedirects(), delegateQueue: nil)

    init(window: UIWindow) {
        self.window = window
        self.store = RefreshStore(client: clientID)
    }

    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor { window }

    private func authorize() async throws -> [String: String] {
        let state = UUID().uuidString
        let verifier = base64url(Data((0..<32).map { _ in UInt8.random(in: 0...255) }))
        let challenge = base64url(Data(SHA256.hash(data: Data(verifier.utf8))))
        let query = form(["client_id": store.client, "response_type": "code", "redirect_url": redirect,
                          "scope": scope, "state": state, "code_challenge": challenge,
                          "code_challenge_method": "S256", "prompt": "select_account"])
        guard let url = URL(string: authorizeURL + "?" + query) else { throw URLError(.badURL) }
        defer { session = nil }
        let callback: URL = try await withCheckedThrowingContinuation { continuation in
            let browser = ASWebAuthenticationSession(url: url, callbackURLScheme: callbackScheme) {
                url, error in
                if let url { continuation.resume(returning: url) }
                else { continuation.resume(throwing: error ?? URLError(.cancelled)) }
            }
            browser.presentationContextProvider = self
            browser.prefersEphemeralWebBrowserSession = true
            session = browser
            if !browser.start() { continuation.resume(throwing: LoginError.message("无法打开系统登录页面。")) }
        }
        guard let parts = URLComponents(url: callback, resolvingAgainstBaseURL: false),
              parts.scheme == callbackScheme, parts.host == "auth",
              (parts.path.isEmpty || parts.path == "/"), let items = parts.queryItems,
              items.filter({ $0.name == "state" }).map(\.value) == [state],
              let code = items.first(where: { $0.name == "code" })?.value, !code.isEmpty else {
            throw LoginError.message("微软授权已取消或回调参数无效。")
        }
        return ["grant_type": "authorization_code", "code": code,
                "redirect_url": redirect, "code_verifier": verifier]
    }

    private func request(_ endpoint: String, _ stage: String, json: [String: Any]? = nil,
                         fields: [String: String]? = nil, bearer: String? = nil) async throws -> [String: Any] {
        guard let url = URL(string: endpoint) else { throw URLError(.badURL) }
        var req = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 35)
        if let bearer { req.setValue("Bearer " + bearer, forHTTPHeaderField: "Authorization") }
        if let json {
            req.httpMethod = "POST"
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try JSONSerialization.data(withJSONObject: json)
        } else if let fields {
            req.httpMethod = "POST"
            req.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
            req.httpBody = Data(form(fields).utf8)
        }
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        let (data, response) = try await network.data(for: req)
        let code = (response as? HTTPURLResponse)?.statusCode ?? 0
        let result = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
        if code == 404 && bearer != nil { throw LoginError.message("账号未找到 Minecraft Java 版角色。") }
        if fields != nil && result?["error"] as? String == "invalid_grant" {
            try store.clear()
            throw LoginError.message("授权已失效，请重新登录。")
        }
        guard (200..<300).contains(code), let result else {
            let xerr = (result?["XErr"] as? NSNumber).map { " · Xbox \($0)" } ?? ""
            throw LoginError.message("\(stage) 失败（HTTP \(code)\(xerr)）")
        }
        return result
    }

    func login() async throws -> [String: String] {
        var fields: [String: String]
        if let token = store.read() {
            fields = ["grant_type": "refresh_token", "refresh_token": token]
        } else {
            fields = try await authorize()
        }
        fields["client_id"] = store.client
        fields["scope"] = scope
        let msa = try await request(tokenURL, "Microsoft", fields: fields)
        guard let access = msa["access_token"] as? String, !access.isEmpty else {
            throw LoginError.message("Microsoft 未返回有效会话。")
        }
        if let refresh = msa["refresh_token"] as? String, !refresh.isEmpty { try store.save(refresh) }
        let xbox = try await request("https://user.auth.xboxlive.com/user/authenticate", "Xbox Live", json: [
            "Properties": ["AuthMethod": "RPS", "SiteName": "user.auth.xboxlive.com", "RpsTicket": access],
            "RelyingParty": "http://auth.xboxlive.com", "TokenType": "JWT"
        ])
        guard let ticket = xbox["Token"] as? String, !ticket.isEmpty else { throw LoginError.message("Xbox 登录失败。") }
        let xsts = try await request("https://xsts.auth.xboxlive.com/xsts/authorize", "XSTS", json: [
            "Properties": ["SandboxId": "RETAIL", "UserTokens": [ticket]],
            "RelyingParty": "rp://api.minecraftservices.com/", "TokenType": "JWT"
        ])
        guard let claims = xsts["DisplayClaims"] as? [String: Any], let users = claims["xui"] as? [[String: Any]],
              let hash = users.first?["uhs"] as? String, !hash.isEmpty,
              let token = xsts["Token"] as? String, !token.isEmpty else { throw LoginError.message("Xbox 账号缺少游戏身份。") }
        let base = "https://api.minecraftservices.com"
        let mc = try await request(base + "/authentication/login_with_xbox", "Minecraft 登录", json: [
            "identityToken": "XBL3.0 x=\(hash);\(token)"
        ])
        guard let game = mc["access_token"] as? String, !game.isEmpty else { throw LoginError.message("获取 Minecraft 会话失败。") }
        let profile = try await request(base + "/minecraft/profile", "Minecraft 角色", bearer: game)
        guard let name = profile["name"] as? String, let id = profile["id"] as? String,
              name.wholeMatch(of: /[a-zA-Z0-9_]{1,16}/) != nil, id.wholeMatch(of: /[a-fA-F0-9]{32}/) != nil else {
            throw LoginError.message("Minecraft 角色资料无效。")
        }
        return ["--username": name, "--uuid": id, "--accessToken": game, "--userType": "msa"]
    }

    var hasSession: Bool { store.read() != nil }

    func logout() throws { try store.clear() }
}
