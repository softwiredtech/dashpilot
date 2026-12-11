import SwiftUI

/// Commands > Controls: Home Assistant webhooks.
struct HomeAssistantSection: View {
    @Environment(ConnectionViewModel.self) private var connectionVM

    @State private var expanded = false
    @State private var adding = false

    var body: some View {
        DisclosureGroup(isExpanded: $expanded) {
            VStack(alignment: .leading, spacing: 10) {
                Text("Webhooks saved here can be bound to multi-finger taps in Multi-touch.")
                    .foregroundColor(.dashTextMuted)
                    .font(.system(size: 13))
                    .padding(.leading, 4)

                ForEach(connectionVM.haHooks) { hook in
                    WebhookCard(hook: hook)
                }

                if adding {
                    WebhookEditor(
                        initialLabel: "",
                        urlRequired: true,
                        onSave: { label, url in
                            let ok = connectionVM.addHaWebhook(label: label, url: url)
                            if ok { adding = false }
                            return ok
                        },
                        onCancel: { adding = false }
                    )
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .background(Color.dashBackground)
                    .clipShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
                } else {
                    Button { adding = true } label: {
                        HStack(spacing: 8) {
                            Image(systemName: "plus")
                                .font(.system(size: 18, weight: .semibold))
                            Text("Add webhook")
                                .font(.system(size: 15, weight: .semibold))
                        }
                        .foregroundColor(.dashAccent)
                        .padding(.horizontal, 4)
                        .padding(.vertical, 8)
                    }
                }
            }
            .padding(.top, 12)
        } label: {
            HStack(spacing: 12) {
                Image(systemName: "house.fill")
                    .foregroundColor(.dashAccent)
                    .frame(width: 24)
                    .accessibilityHidden(true)
                Text("Home Assistant")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundColor(.white)
                Spacer()
                Text(connectionVM.haHooks.count, format: .number)
                    .font(.system(size: 13))
                    .foregroundColor(.dashTextMuted)
            }
            .frame(minHeight: 32)
        }
        .tint(.dashAccent)
        .padding(16)
        .background(Color.dashSurface)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .animation(.easeInOut(duration: 0.2), value: expanded)
        .onAppear { connectionVM.reloadHaWebhooks() }
    }
}

private struct WebhookCard: View {
    @Environment(ConnectionViewModel.self) private var connectionVM
    let hook: HomeAssistantWebhooks.Hook

    @State private var editing = false
    @State private var testing = false
    @State private var confirmDelete = false

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if editing {
                WebhookEditor(
                    initialLabel: hook.label,
                    urlRequired: false,
                    onSave: { label, url in
                        let ok = connectionVM.updateHaWebhook(id: hook.id, label: label, url: url)
                        if ok { editing = false }
                        return ok
                    },
                    onCancel: { editing = false }
                )
            } else {
                Text(hook.label.isEmpty ? String(localized: "Unnamed webhook") : hook.label)
                    .foregroundColor(.white)
                    .font(.system(size: 15, weight: .semibold))
                if hook.maskedUrl.isEmpty {
                    Text("No webhook URL saved")
                        .foregroundColor(.dashError)
                        .font(.system(size: 13))
                        .padding(.top, 2)
                } else {
                    Text(verbatim: hook.maskedUrl)
                        .foregroundColor(.dashTextMuted)
                        .font(.system(size: 13))
                        .lineLimit(1)
                        .truncationMode(.middle)
                        .padding(.top, 2)
                }
                HStack(spacing: 8) {
                    Button {
                        testing = true
                        Task { @MainActor in
                            let result = await HomeAssistantWebhooks.fire(id: hook.id, fingers: nil)
                            testing = false
                            connectionVM.showHaResult(result)
                        }
                    } label: {
                        Text("Send")
                            .font(.system(size: 15, weight: .medium))
                            .foregroundColor(.white)
                            .padding(.horizontal, 16)
                            .frame(height: 36)
                            .background(testing || hook.maskedUrl.isEmpty ? Color.dashDisabled : Color.dashAccent)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                    .disabled(testing || hook.maskedUrl.isEmpty)

                    Button { editing = true } label: {
                        Text("Edit")
                            .font(.system(size: 15, weight: .medium))
                            .foregroundColor(.white)
                            .padding(.horizontal, 16)
                            .frame(height: 36)
                            .overlay(RoundedRectangle(cornerRadius: 8).stroke(Color.dashBorder))
                    }

                    Spacer()

                    Button { confirmDelete = true } label: {
                        Text("Delete")
                            .font(.system(size: 15))
                            .foregroundColor(.dashError)
                    }
                }
                .padding(.top, 8)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.dashBackground)
        .clipShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
        .alert("Delete webhook?", isPresented: $confirmDelete) {
            Button("Delete", role: .destructive) { connectionVM.deleteHaWebhook(id: hook.id) }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Taps bound to this webhook are removed too.")
        }
    }
}

/// When editing, a blank URL keeps the stored one.
private struct WebhookEditor: View {
    let initialLabel: String
    let urlRequired: Bool
    let onSave: (_ label: String, _ url: String) -> Bool
    let onCancel: () -> Void

    @State private var nameDraft = ""
    @State private var urlDraft = ""
    @State private var urlInvalid = false

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Name")
                .foregroundColor(.dashTextMuted)
                .font(.system(size: 13))
            TextField("", text: $nameDraft, prompt: Text("Open garage").foregroundColor(.dashTextSubtle))
                .foregroundColor(.white)
                .font(.system(size: 15))
                .submitLabel(.next)
                .onChange(of: nameDraft) { _, new in
                    if new.count > 40 { nameDraft = String(new.prefix(40)) }
                }
                .padding(.horizontal, 12)
                .frame(height: 40)
                .background(Color(white: 0.1))
                .clipShape(RoundedRectangle(cornerRadius: 8))

            Text(urlRequired ? LocalizedStringKey("Webhook URL") : LocalizedStringKey("New webhook URL (optional)"))
                .foregroundColor(.dashTextMuted)
                .font(.system(size: 13))
            TextField("", text: $urlDraft,
                      prompt: Text(verbatim: "https://example.ui.nabu.casa/api/webhook/…").foregroundColor(.dashTextSubtle))
                .foregroundColor(.white)
                .font(.system(size: 15))
                .keyboardType(.URL)
                .textContentType(.URL)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.done)
                .onChange(of: urlDraft) { _, _ in urlInvalid = false }
                .padding(.horizontal, 12)
                .frame(height: 40)
                .background(Color(white: 0.1))
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(urlInvalid ? Color.dashError : Color.clear))
                .clipShape(RoundedRectangle(cornerRadius: 8))

            Group {
                if urlInvalid {
                    Text("Use the https address ending in /api/webhook/ and the webhook ID.")
                } else if urlRequired {
                    Text("Paste the URL from the automation's Webhook trigger. It is stored in this iPhone's Keychain, shown masked, and never sent to the DashKit.")
                } else {
                    Text("Leave the URL empty to keep the saved one.")
                }
            }
            .foregroundColor(urlInvalid ? .dashError : .dashTextMuted)
            .font(.system(size: 13))
            .fixedSize(horizontal: false, vertical: true)

            HStack(spacing: 8) {
                let canSave = !urlRequired || !urlDraft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                Button {
                    if !onSave(nameDraft, urlDraft) { urlInvalid = true }
                } label: {
                    Text("Save")
                        .font(.system(size: 15, weight: .medium))
                        .foregroundColor(.white)
                        .padding(.horizontal, 16)
                        .frame(height: 36)
                        .background(canSave ? Color.dashAccent : Color.dashDisabled)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }
                .disabled(!canSave)

                Button(action: onCancel) {
                    Text("Cancel")
                        .font(.system(size: 15, weight: .medium))
                        .foregroundColor(.white)
                        .padding(.horizontal, 16)
                        .frame(height: 36)
                        .overlay(RoundedRectangle(cornerRadius: 8).stroke(Color.dashBorder))
                }
            }
        }
        .onAppear { nameDraft = initialLabel }
    }
}
