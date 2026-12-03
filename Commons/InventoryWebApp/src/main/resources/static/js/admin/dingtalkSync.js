/**
 * 钉钉数据表单拉取（客户管理 / 项目名称 / 供应商 通用）
 * 调用 /dingTalkSync/preview、/dingTalkSync/apply（表单名称由用户手动输入）
 */
(function (window, $) {
    'use strict';

    var BASE = (function () {
        var scripts = document.getElementsByTagName('script');
        for (var i = 0; i < scripts.length; i++) {
            var src = scripts[i].src || '';
            if (src.indexOf('dingtalkSync.js') >= 0) {
                var p = src.replace(/^https?:\/\/[^/]+/, '');
                var idx = p.indexOf('/js/admin/dingtalkSync.js');
                if (idx >= 0) return p.substring(0, idx + 1);
            }
        }
        return '/';
    })();

    var currentModule = '', moduleName = '', previewRows = [], modalReady = false;

    // 仅用于界面提示，真正的模块校验始终在服务端进行
    var MODULE_HINTS = {
        customer: { name: '客户管理', keyword: '客户信息' },
        pname: { name: '项目名称', keyword: '内部项目汇总表' },
        supplier: { name: '供应商', keyword: '供应商信息' }
    };

    function esc(v) {
        return String(v == null ? '' : v)
            .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }

    function showMsg(text, isErr) {
        var $m = $('#dingSyncMsg');
        $m.attr('class', 'alert ' + (isErr ? 'alert-danger' : 'alert-info')).html(esc(text)).show();
    }

    function loading(on) {
        $('#dingSyncLoading').toggle(!!on);
        $('#dingPreviewBtn, #dingApplyBtn, #dingBackBtn').prop('disabled', !!on);
    }

    function buildModal() {
        if (modalReady) return;
        var html = ''
            + '<div class="modal fade" id="dingSyncModal" tabindex="-1" role="dialog" aria-hidden="true">'
            + '  <div class="modal-dialog modal-lg" role="document" style="width:92%;max-width:1200px;">'
            + '    <div class="modal-content">'
            + '      <div class="modal-header">'
            + '        <button type="button" class="close" data-dismiss="modal" aria-label="Close"><span aria-hidden="true">&times;</span></button>'
            + '        <h4 class="modal-title" id="dingSyncTitle">从钉钉拉取数据</h4>'
            + '      </div>'
            + '      <div class="modal-body">'
            + '        <div id="dingStep1">'
            + '          <div class="form-group">'
            + '            <label for="dingFormName">输入钉钉数据表单名称</label>'
            + '            <input type="text" id="dingFormName" class="form-control" autocomplete="off" placeholder="请输入表单名称，例如：客户信息（也支持直接粘贴 formCode）">'
            + '            <p class="help-block" id="dingFormTip"></p>'
            + '          </div>'
            + '          <button type="button" class="btn btn-primary" id="dingPreviewBtn">开始拉取</button>'
            + '        </div>'
            + '        <div id="dingStep2" style="display:none;">'
            + '          <div id="dingStats" class="alert alert-info"></div>'
            + '          <div id="dingDiffWrap" style="max-height:460px;overflow:auto;"></div>'
            + '          <hr/>'
            + '          <button type="button" class="btn btn-default" id="dingBackBtn">重新选择表单</button> '
            + '          <button type="button" class="btn btn-success" id="dingApplyBtn">确认导入选中项</button>'
            + '        </div>'
            + '        <div id="dingSyncLoading" style="display:none;margin-top:10px;">正在处理，请稍候…</div>'
            + '        <div id="dingSyncMsg" class="alert" style="display:none;margin-top:10px;"></div>'
            + '      </div>'
            + '    </div>'
            + '  </div>'
            + '</div>';
        $('body').append(html);
        modalReady = true;

        $('#dingFormName').on('input', function () {
            $('#dingSyncMsg').hide();
        });

        $('#dingPreviewBtn').on('click', function () {
            var formName = $.trim($('#dingFormName').val());
            if (!formName) { showMsg('请输入钉钉表单名称', true); return; }
            $('#dingStep2').hide();
            $('#dingSyncMsg').hide();
            loading(true);
            $.ajax({
                url: BASE + 'dingTalkSync/preview',
                type: 'POST',
                data: { module: currentModule, formName: formName },
                dataType: 'json',
                success: function (res) {
                    loading(false);
                    if (!res.ok) { showMsg(res.msg, true); return; }
                    renderPreview(res);
                },
                error: function (xhr) {
                    loading(false);
                    showMsg('拉取失败：' + (xhr.responseText || xhr.status), true);
                }
            });
        });

        $('#dingBackBtn').on('click', function () {
            $('#dingStep2').hide();
            $('#dingStep1').show();
            $('#dingSyncMsg').hide();
        });

        $('#dingApplyBtn').on('click', function () {
            var arr = [];
            $('.ding-row-check:checked').each(function () {
                var i = $(this).attr('data-i');
                var row = previewRows[i];
                var o = { id: row.id || '', selected: true };
                $('.ding-field[data-i="' + i + '"]').each(function () {
                    o[$(this).attr('data-key')] = $(this).val();
                });
                arr.push(o);
            });
            if (!arr.length) { showMsg('请先勾选要导入的数据', true); return; }
            if (!window.confirm('确认导入选中的 ' + arr.length + ' 条数据？')) return;
            loading(true);
            $.ajax({
                url: BASE + 'dingTalkSync/apply?module=' + encodeURIComponent(currentModule),
                type: 'POST',
                contentType: 'application/json;charset=UTF-8',
                data: JSON.stringify(arr),
                dataType: 'json',
                success: function (res) {
                    loading(false);
                    if (!res.ok) { showMsg(res.msg, true); return; }
                    window.alert(res.msg);
                    location.reload();
                },
                error: function (xhr) {
                    loading(false);
                    showMsg('导入失败：' + (xhr.responseText || xhr.status), true);
                }
            });
        });
    }

    function renderPreview(res) {
        previewRows = res.rows || [];
        $('#dingStats').html('钉钉表单：<b>' + esc(res.formName) + '</b>'
            + (res.person ? '　<span class="text-primary">按提交人过滤：<b>' + esc(res.person) + '</b></span>' : '')
            + '　完全一致已忽略：<b>' + res.same
            + '</b> 条　需确认：<b>' + res.total + '</b> 条（可修改表格内容后再勾选导入）');

        if (!previewRows.length) {
            $('#dingDiffWrap').html('<div class="alert alert-success">没有需要确认的数据，全部与本地一致。</div>');
            $('#dingStep1').hide();
            $('#dingStep2').show();
            return;
        }

        var fields = previewRows[0].fields || [];
        var html = '<table class="table table-bordered table-striped" style="font-size:12px;margin-bottom:0;">'
            + '<thead><tr><th style="width:46px;">选择</th><th style="width:60px;">类型</th>';
        for (var k = 0; k < fields.length; k++) {
            html += '<th style="min-width:130px;">' + esc(fields[k].label) + '</th>';
        }
        html += '<th style="min-width:150px;">本地当前值</th><th style="min-width:160px;">说明</th></tr></thead><tbody>';
        for (var i = 0; i < previewRows.length; i++) {
            var row = previewRows[i];
            var conflict = row.action === '冲突';
            html += '<tr' + (conflict ? ' class="danger"' : '') + '>'
                + '<td><input type="checkbox" class="ding-row-check" data-i="' + i + '" checked></td>'
                + '<td>' + esc(row.action) + '</td>';
            var locals = [];
            for (var j = 0; j < row.fields.length; j++) {
                var f = row.fields[j];
                if (f.local) locals.push(esc(f.label) + '：' + esc(f.local));
                html += '<td><input type="text" class="form-control input-sm ding-field" data-i="' + i
                    + '" data-key="' + esc(f.key) + '" value="' + esc(f.remote) + '" title="钉钉值（可修改）"></td>';
            }
            html += '<td>' + (locals.join('<br/>') || '—') + '</td>'
                + '<td>' + esc(row.note) + (row.title ? '<br/><span class="text-muted">' + esc(row.title) + '</span>' : '') + '</td>'
                + '</tr>';
        }
        html += '</tbody></table>';
        $('#dingDiffWrap').html(html);
        $('#dingStep1').hide();
        $('#dingStep2').show();
    }

    window.openDingTalkSync = function (module) {
        currentModule = module;
        var hint = MODULE_HINTS[module] || { name: module, keyword: '' };
        moduleName = hint.name;
        buildModal();
        $('#dingSyncModal').modal({ backdrop: 'static', keyboard: false });
        $('#dingStep2').hide();
        $('#dingStep1').show();
        $('#dingSyncMsg').hide();
        $('#dingFormName').val('');
        $('#dingSyncTitle').text('从钉钉拉取数据 - ' + moduleName);
        $('#dingFormTip').text('当前模块：' + moduleName + '，请输入「' + hint.keyword
            + '」（拉全部）；也可输入「某某的' + hint.keyword + '」只拉该人提交的数据。其他表单会被服务端拒绝。');
    };

})(window, jQuery);
