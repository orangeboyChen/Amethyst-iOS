import UIKit

@MainActor
@objc(SableLogin)
final class LoginView: UIViewController {
    private let server = UITextField()
    private let status = UILabel()
    private let login = UIButton(configuration: .filled())
    private let offline = UIButton(configuration: .gray())
    private let forget = UIButton(configuration: .plain())
    private var auth: MicrosoftLogin?
    private var startGame: (([String: String], String) -> Void)?
    private let client = Bundle.main.object(forInfoDictionaryKey: "MicrosoftClientID") as? String ?? ""

    @objc init(server: String, start: @escaping ([String: String], String) -> Void) {
        self.startGame = start
        super.init(nibName: nil, bundle: nil)
        self.server.text = server
        modalPresentationStyle = .fullScreen
    }

    required init?(coder: NSCoder) { fatalError("Programmatic view controller") }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .systemBackground
        let title = UILabel()
        title.text = "Minecraft Java  ·  1.21.1"
        title.font = .preferredFont(forTextStyle: .title2)
        let stack = UIStackView(arrangedSubviews: [title, server, status, login, offline, forget])
        stack.axis = .vertical
        stack.spacing = 8
        stack.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(stack)
        let guide = view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            stack.centerXAnchor.constraint(equalTo: guide.centerXAnchor),
            stack.centerYAnchor.constraint(equalTo: guide.centerYAnchor),
            stack.widthAnchor.constraint(equalToConstant: 410)
        ])
        server.borderStyle = .roundedRect
        server.autocapitalizationType = .none
        server.autocorrectionType = .no
        server.placeholder = "服务器地址（留空进入主菜单）"
        server.returnKeyType = .done
        server.addAction(UIAction { [weak self] _ in self?.server.resignFirstResponder() }, for: .editingDidEndOnExit)
        status.text = "请用拥有 Minecraft Java 版的个人微软账号登录"
        status.textColor = .secondaryLabel
        status.font = .preferredFont(forTextStyle: .footnote)
        status.numberOfLines = 2
        login.setTitle("使用 Microsoft 登录并启动", for: .normal)
        login.addAction(UIAction { [weak self] _ in self?.signIn() }, for: .touchUpInside)
        offline.setTitle("离线启动（仅主菜单）", for: .normal)
        offline.addAction(UIAction { [weak self] _ in self?.launch([:], server: "") }, for: .touchUpInside)
        forget.setTitle("清除本机登录", for: .normal)
        forget.addAction(UIAction { [weak self] _ in
            guard let self else { return }
            do {
                try self.auth?.logout()
                self.status.text = "本机登录已清除。"
            } catch { self.status.text = error.localizedDescription }
        }, for: .touchUpInside)
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        if let window = view.window, UUID(uuidString: client) != nil {
            auth = MicrosoftLogin(window: window, client: client)
        }
        forget.isHidden = auth == nil
    }

    private func signIn() {
        view.endEditing(true)
        guard let auth else {
            status.text = "请先在构建时配置有 Minecraft API 权限的 SABLE_MS_CLIENT_ID。"
            return
        }
        let host = (server.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        guard host.isEmpty || (host.count <= 255 && host.wholeMatch(of: /[a-zA-Z0-9.\[\]:_-]+/) != nil) else {
            status.text = "请填写服务器域名或 IP，可附带端口。"
            return
        }
        status.text = "正在验证 Microsoft、Xbox 和 Minecraft 账号…"
        login.isEnabled = false
        offline.isEnabled = false
        forget.isEnabled = false
        server.isEnabled = false
        Task {
            do {
                let profile = try await auth.login()
                launch(profile, server: host)
            } catch {
                status.text = error.localizedDescription
                login.isEnabled = true
                offline.isEnabled = true
                forget.isEnabled = true
                server.isEnabled = true
            }
        }
    }

    private func launch(_ profile: [String: String], server: String) {
        let action = startGame
        startGame = nil
        dismiss(animated: false) { action?(profile, server) }
    }
}
