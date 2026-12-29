import UIKit
import AuthenticationServices

@MainActor
@objc(SableLogin)
final class LoginView: UIViewController {
    private let play = UIButton(configuration: .filled())
    private let settings = UIButton(configuration: .plain())
    private let defaults = UserDefaults.standard
    private let packagedID = Bundle.main.object(forInfoDictionaryKey: "MicrosoftClientID") as? String ?? ""
    private var auth: MicrosoftLogin?
    private var startGame: (([String: String], String) -> Void)?
    private var address: String

    private var client: String {
        packagedID.isEmpty ? defaults.string(forKey: "publicClientID") ?? "" : packagedID
    }

    @objc init(server: String, start: @escaping ([String: String], String) -> Void) {
        self.startGame = start
        self.address = server
        super.init(nibName: nil, bundle: nil)
        modalPresentationStyle = .fullScreen
    }

    required init?(coder: NSCoder) { fatalError("Use init(server:start:)") }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .systemBackground
        let guide = view.safeAreaLayoutGuide
        play.configuration?.cornerStyle = .capsule
        play.translatesAutoresizingMaskIntoConstraints = false
        play.addAction(UIAction { [weak self] _ in self?.signIn() }, for: .touchUpInside)
        settings.setImage(UIImage(systemName: "gearshape"), for: .normal)
        settings.accessibilityLabel = "设置"
        settings.translatesAutoresizingMaskIntoConstraints = false
        settings.addAction(UIAction { [weak self] _ in self?.configure() }, for: .touchUpInside)
        view.addSubview(play)
        view.addSubview(settings)
        NSLayoutConstraint.activate([
            play.centerXAnchor.constraint(equalTo: guide.centerXAnchor),
            play.centerYAnchor.constraint(equalTo: guide.centerYAnchor),
            play.widthAnchor.constraint(equalToConstant: 220),
            play.heightAnchor.constraint(equalToConstant: 48),
            settings.trailingAnchor.constraint(equalTo: guide.trailingAnchor, constant: -10),
            settings.topAnchor.constraint(equalTo: guide.topAnchor, constant: 6),
            settings.widthAnchor.constraint(equalToConstant: 44),
            settings.heightAnchor.constraint(equalToConstant: 44)
        ])
        updateButton()
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        if auth == nil { bindAccount() }
    }

    private func bindAccount() {
        if let window = view.window, UUID(uuidString: client) != nil {
            auth = MicrosoftLogin(window: window, client: client)
        }
        updateButton()
    }

    private func updateButton() {
        play.setTitle(auth?.hasSession == true ? "进入游戏" : "微软登录", for: .normal)
    }

    private func message(_ text: String) {
        let alert = UIAlertController(title: text, message: nil, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "好", style: .default))
        present(alert, animated: true)
    }

    private func configure() {
        let alert = UIAlertController(title: "设置", message: nil, preferredStyle: .alert)
        alert.addTextField { field in
            field.text = self.address
            field.placeholder = "服务器地址"
            field.autocapitalizationType = .none
            field.autocorrectionType = .no
            field.keyboardType = .URL
        }
        let needsClient = UUID(uuidString: client) == nil
        if needsClient {
            alert.addTextField { field in
                field.placeholder = "Microsoft 应用 ID"
                field.autocapitalizationType = .none
                field.autocorrectionType = .no
            }
        }
        if auth?.hasSession == true {
            alert.addAction(UIAlertAction(title: "退出登录", style: .destructive) { [weak self] _ in
                do {
                    try self?.auth?.logout()
                    self?.updateButton()
                } catch { self?.message(error.localizedDescription) }
            })
        }
        let save = UIAlertAction(title: "保存", style: .default) { [weak self, weak alert] _ in
            guard let self, let fields = alert?.textFields else { return }
            let host = (fields[0].text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            guard Self.validServer(host) else { message("服务器地址无效"); return }
            if needsClient {
                let id = (fields[1].text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                guard UUID(uuidString: id) != nil else { message("应用 ID 无效"); return }
                defaults.set(id, forKey: "publicClientID")
                bindAccount()
            }
            address = host
            defaults.set(host, forKey: "lastServer")
        }
        alert.addAction(save)
        alert.addAction(UIAlertAction(title: "取消", style: .cancel))
        present(alert, animated: true)
    }

    static func validServer(_ host: String) -> Bool {
        guard !host.isEmpty, host.count <= 255,
              host.wholeMatch(of: /(?:[a-zA-Z0-9_](?:[a-zA-Z0-9_-]*[a-zA-Z0-9_])?(?:\.[a-zA-Z0-9_](?:[a-zA-Z0-9_-]*[a-zA-Z0-9_])?)*|\[[0-9a-fA-F:]+\])(?::[0-9]{1,5})?/) != nil,
              let parsed = URLComponents(string: "minecraft://" + host),
              let hostname = parsed.host, !hostname.isEmpty else { return false }
        return (1...65535).contains(parsed.port ?? 25565)
    }

    private func signIn() {
        guard let auth, Self.validServer(address) else { configure(); return }
        settings.isEnabled = false
        play.isEnabled = false
        play.configuration?.showsActivityIndicator = true
        Task {
            do {
                let profile = try await auth.login()
                let start = startGame
                startGame = nil
                dismiss(animated: false) { start?(profile, self.address) }
            } catch {
                play.configuration?.showsActivityIndicator = false
                play.isEnabled = true
                settings.isEnabled = true
                updateButton()
                if (error as? ASWebAuthenticationSessionError)?.code != .canceledLogin {
                    message(error.localizedDescription)
                }
            }
        }
    }
}
